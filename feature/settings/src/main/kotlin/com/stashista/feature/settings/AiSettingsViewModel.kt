package com.stashista.feature.settings

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiKeyChoice
import com.stashista.core.model.AiReach
import com.stashista.core.model.AiSettingsState
import com.stashista.core.model.AiStop
import com.stashista.core.model.AppServices
import com.stashista.core.model.AppSettings
import com.stashista.core.model.Failure
import com.stashista.core.model.KeyTest
import com.stashista.core.model.ModelList
import com.stashista.core.model.Outcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import com.stashista.core.model.aiDay
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** [state] is the contract state; the rest is what only this screen needs. */
internal data class AiSettingsUi(
    val state: AiSettingsState = AiSettingsState(),
    val testedKey: Long? = null, // the key [AiSettingsState.testResult] belongs to
    val confirmDelete: Long? = null,
    val refreshingModels: Boolean = false,
    val adding: Boolean = false,
    val reach: AiReach = AiReach(listOf("Groq")), // who links may be sent to, and the daily links without an own key
    val choices: List<AiKeyChoice> = emptyList(), // the companies a person's own key can be from
)

internal sealed interface AiNotice {
    data object KeySaved : AiNotice
    data object KeyRemoved : AiNotice
    data class KeyProblemFound(val problem: KeyProblem) : AiNotice
    data class Problem(val reason: Failure) : AiNotice
    data class ModelsRefreshed(val count: Int) : AiNotice
    data class ModelsFailed(val reason: Failure) : AiNotice
}

internal interface AiSettingsActions {
    fun setAiOn(on: Boolean)
    fun setAutoSort(on: Boolean)
    fun setSortReels(on: Boolean)
    /** The person said yes (or no longer) to sending links to these companies. */
    fun allowCompanies(companies: Collection<String>, allowed: Boolean)
    /**
     * [defaultName] makes "Key n" in the phone's language; it is used when [nickname] is blank. [secret] is
     * `AiKeyChoice.secret`, [provider] its id. [replaces] is removed once the new key is stored, which takes its place.
     */
    fun addKey(nickname: String, secret: String, defaultName: (Int) -> String, provider: String = "groq", replaces: Long? = null, onAdded: () -> Unit)
    /** Tests a typed, unsaved key (v1.2). The key is only an argument: it is not kept. */
    fun testSecret(secret: String, company: String = "groq")
    fun setKeyEnabled(id: Long, enabled: Boolean)
    fun move(id: Long, up: Boolean)
    fun askDelete(id: Long?)
    fun delete(id: Long)
    fun testKey(id: Long)
    fun toggleModels()
    /** [secret] = the typed key, tried first; null = the saved key. */
    fun refreshModels(secret: String? = null)
    fun setModel(job: AiJob, model: String?)
    fun noticeShown()
}

/**
 * Settings → AI sorting and the hidden key page, over [AppServices]. The key text never reaches this class's state: [addKey] gets it as an argument, hands it to the
 * repository and forgets it. Only "models section open" and "which key is being deleted" are kept in [saved] (not secret).
 * [today] is the day of the request counter, in the phone's time zone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class AiSettingsViewModel(
    private val services: AppServices,
    private val saved: SavedStateHandle = SavedStateHandle(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
    /** Emits the time now and again at each local midnight, so "used today" starts from 0 while the page is open. */
    private val dayTicks: Flow<Long> = midnightTicks(clock, zone),
) : ViewModel(), AiSettingsActions {
    private val provider get() = (services.settings.settings.value ?: AppSettings()).aiProvider
    private val models = MutableStateFlow<ModelList?>(null)
    private val testing = MutableStateFlow<Long?>(null)
    private val result = MutableStateFlow<Pair<Long, KeyTest>?>(null)
    private val refreshing = MutableStateFlow(false)
    private val adding = MutableStateFlow(false)
    val notice = MutableStateFlow<AiNotice?>(null)

    private val usedToday = dayTicks.map { aiDay(Instant.ofEpochMilli(it), zone) }.distinctUntilChanged()
        .flatMapLatest { services.aiStore.observeRequests(it) }.catch { emit(0) }
    private val keys = services.aiKeys.observeAll().catch { emit(emptyList()) }

    private val parts = combine(
        services.settings.settings, keys, usedToday, models,
        saved.getStateFlow(MODELS_OPEN, false),
    ) { settings, keys, used, models, open ->
        AiSettingsState(settings ?: AppSettings(), keys, used, models, open)
    }

    val ui: StateFlow<AiSettingsUi> = combine(
        parts, testing, result, saved.getStateFlow<Long?>(CONFIRM_DELETE, null), refreshing, adding, services.ai.reach,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val result = values[2] as Pair<Long, KeyTest>?
        AiSettingsUi(
            (values[0] as AiSettingsState).copy(testingKey = values[1] as Long?, testResult = result?.second),
            result?.first, values[3] as Long?, values[4] as Boolean, values[5] as Boolean, values[6] as AiReach,
            services.ai.keyChoices,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AiSettingsUi())

    init {
        launchSafely { models.value = services.aiStore.models(provider) }
    }

    override fun setAiOn(on: Boolean) = update { it.copy(aiOn = on) }
    override fun setAutoSort(on: Boolean) = update { it.copy(aiAutoSort = on) }
    override fun setSortReels(on: Boolean) = update { it.copy(aiSortReels = on) }
    override fun allowCompanies(companies: Collection<String>, allowed: Boolean) =
        update { it.copy(aiCompanies = if (allowed) it.aiCompanies + companies else it.aiCompanies - companies.toSet()) }

    override fun setModel(job: AiJob, model: String?) = update { s ->
        s.copy(aiModels = if (model == null) s.aiModels - job else s.aiModels + (job to model))
    }

    /** The key is checked here and again by the repository. [onAdded] runs after it was stored, so the screen can clear the field. */
    override fun addKey(nickname: String, secret: String, defaultName: (Int) -> String, provider: String, replaces: Long?, onAdded: () -> Unit) {
        keyProblem(secret)?.let { notice.value = AiNotice.KeyProblemFound(it); return }
        if (!adding.compareAndSet(false, true)) return // a second tap on Save while the first is working
        viewModelScope.launch {
            try {
                val name = nickname.trim().ifEmpty { nextKeyName(ui.value.state.keys.map { it.nickname }, defaultName) }
                when (val r = services.aiKeys.add(provider, name, secret.trim())) {
                    is Outcome.Ok -> {
                        if (replaces != null) takePlace(r.value, replaces)
                        notice.value = AiNotice.KeySaved
                        onAdded()
                    }
                    is Outcome.Failed -> notice.value = when (r.reason) {
                        Failure.EMPTY_NAME -> AiNotice.KeyProblemFound(KeyProblem.EMPTY)
                        Failure.INVALID_NAME -> AiNotice.KeyProblemFound(KeyProblem.TOO_SHORT)
                        else -> AiNotice.Problem(r.reason)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice.value = AiNotice.Problem(Failure.STORAGE) // never e.message
            } finally {
                adding.value = false
            }
        }
    }

    /** The new key moves to where the old one was, and the old one is removed. */
    private suspend fun takePlace(new: Long, old: Long) {
        val order = services.aiKeys.observeAll().first().map { it.id }.filter { it != new }.map { if (it == old) new else it }
        services.aiKeys.delete(old)
        if (result.value?.first == old) result.value = null
        services.aiKeys.reorder(order)
    }

    override fun setKeyEnabled(id: Long, enabled: Boolean) = launchSafely { services.aiKeys.setEnabled(id, enabled) }

    override fun move(id: Long, up: Boolean) {
        val ids = ui.value.state.keys.map { it.id }
        val from = ids.indexOf(id)
        val to = if (up) from - 1 else from + 1
        if (from < 0 || to !in ids.indices) return
        val order = ids.toMutableList().also { it.add(to, it.removeAt(from)) }
        launchSafely { services.aiKeys.reorder(order) }
    }

    override fun askDelete(id: Long?) { saved[CONFIRM_DELETE] = id }

    override fun delete(id: Long) {
        saved[CONFIRM_DELETE] = null
        if (result.value?.first == id) result.value = null
        launchSafely { services.aiKeys.delete(id); notice.value = AiNotice.KeyRemoved }
    }

    override fun testKey(id: Long) = runTest(id) { services.ai.testKey(id) }

    override fun testSecret(secret: String, company: String) {
        keyProblem(secret)?.let { notice.value = AiNotice.KeyProblemFound(it); return }
        val key = secret.trim() // only held by this call
        runTest(ENTERED) { services.ai.testSecret(company, key) }
    }

    private fun runTest(target: Long, call: suspend () -> KeyTest) {
        if (!testing.compareAndSet(null, target)) return
        result.value = null
        viewModelScope.launch {
            val outcome = try {
                call()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                KeyTest.Failed(AiStop.ProviderProblem) // never e.message: a provider error could echo a key
            }
            if (outcome is KeyTest.Works) services.aiStore.models(provider)?.let { models.value = it } // the test saved the list
            result.value = target to outcome
            testing.value = null
        }
    }

    override fun toggleModels() { saved[MODELS_OPEN] = !(saved.get<Boolean>(MODELS_OPEN) ?: false) }

    override fun refreshModels(secret: String?) {
        val typed = secret?.trim()?.takeIf { it.isNotEmpty() }
        if (typed != null) keyProblem(typed)?.let { notice.value = AiNotice.KeyProblemFound(it); return }
        if (!refreshing.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                when (val r = services.ai.refreshModels(typed)) {
                    is Outcome.Ok -> {
                        models.value = ModelList(r.value, clock())
                        notice.value = AiNotice.ModelsRefreshed(r.value.size)
                    }
                    is Outcome.Failed -> notice.value = AiNotice.ModelsFailed(r.reason)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice.value = AiNotice.ModelsFailed(Failure.STORAGE)
            } finally {
                refreshing.value = false
            }
        }
    }

    override fun noticeShown() { notice.value = null }

    private fun update(change: (AppSettings) -> AppSettings) = launchSafely { services.settings.update(change) }

    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice.value = AiNotice.Problem(Failure.STORAGE) // never e.message
            }
        }
    }

    private companion object {
        const val MODELS_OPEN = "modelsOpen"
        const val CONFIRM_DELETE = "confirmDelete"
    }
}

/** [AiSettingsUi.testedKey] for a key that was typed and not saved. Saved keys have IDs above 0. */
internal const val ENTERED = 0L

/** The first "Key n" not used yet, counting from the number of keys plus one. */
internal fun nextKeyName(existing: List<String>, name: (Int) -> String): String {
    var n = existing.size + 1
    while (name(n) in existing) n++
    return name(n)
}

/** The time of the next local midnight after [now], in epoch milliseconds. */
internal fun nextMidnight(now: Long, zone: ZoneId): Long =
    Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

/** The time now, then again just after each midnight (also after a time zone or clock change, at the latest within a day). */
internal fun midnightTicks(clock: () -> Long, zone: ZoneId): Flow<Long> = flow {
    while (true) {
        val now = clock()
        emit(now)
        delay((nextMidnight(now, zone) - now).coerceIn(1_000L, 24 * 3_600_000L) + 500L)
    }
}
