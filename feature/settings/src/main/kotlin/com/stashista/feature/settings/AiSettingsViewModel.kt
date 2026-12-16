package com.stashista.feature.settings

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AiJob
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** [state] is the contract state; the rest is what only this screen needs. */
internal data class AiSettingsUi(
    val state: AiSettingsState = AiSettingsState(),
    val testedKey: Long? = null, // the key [AiSettingsState.testResult] belongs to
    val confirmDelete: Long? = null,
    val refreshingModels: Boolean = false,
)

internal sealed interface AiNotice {
    data class KeyProblemFound(val problem: KeyProblem) : AiNotice
    data class Problem(val reason: Failure) : AiNotice
    data class ModelsRefreshed(val count: Int) : AiNotice
    data class ModelsFailed(val reason: Failure) : AiNotice
}

internal interface AiSettingsActions {
    fun setAiOn(on: Boolean)
    fun setAutoSort(on: Boolean)
    fun setSortReels(on: Boolean)
    fun addKey(nickname: String, secret: String, onAdded: () -> Unit)
    fun setKeyEnabled(id: Long, enabled: Boolean)
    fun move(id: Long, up: Boolean)
    fun askDelete(id: Long?)
    fun delete(id: Long)
    fun testKey(id: Long)
    fun toggleModels()
    fun refreshModels()
    fun setModel(job: AiJob, model: String?)
    fun noticeShown()
}

/**
 * Settings → AI over [AppServices]. The key text never reaches this class's state: [addKey] gets it as an argument, hands it to the
 * repository and forgets it. Only "models section open" and "which key is being deleted" are kept in [saved] (not secret).
 * [today] is the day of the request counter, in the phone's time zone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class AiSettingsViewModel(
    private val services: AppServices,
    private val saved: SavedStateHandle = SavedStateHandle(),
    private val today: () -> String = { LocalDate.now().toString() },
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel(), AiSettingsActions {
    private val provider get() = (services.settings.settings.value ?: AppSettings()).aiProvider
    private val models = MutableStateFlow<ModelList?>(null)
    private val testing = MutableStateFlow<Long?>(null)
    private val result = MutableStateFlow<Pair<Long, KeyTest>?>(null)
    private val refreshing = MutableStateFlow(false)
    val notice = MutableStateFlow<AiNotice?>(null)

    private val usedToday = services.settings.settings.flatMapLatest { services.aiStore.observeRequests(today()) }.catch { emit(0) }
    private val keys = services.aiKeys.observeAll().catch { emit(emptyList()) }

    private val parts = combine(
        services.settings.settings, keys, usedToday, models,
        saved.getStateFlow(MODELS_OPEN, false),
    ) { settings, keys, used, models, open ->
        AiSettingsState(settings ?: AppSettings(), keys, used, models, open)
    }

    val ui: StateFlow<AiSettingsUi> = combine(
        parts, testing, result, saved.getStateFlow<Long?>(CONFIRM_DELETE, null), refreshing,
    ) { s, testing, result, confirm, refreshing ->
        AiSettingsUi(s.copy(testingKey = testing, testResult = result?.second), result?.first, confirm, refreshing)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AiSettingsUi())

    init {
        launchSafely { models.value = services.aiStore.models(provider) }
    }

    override fun setAiOn(on: Boolean) = update { it.copy(aiOn = on) }
    override fun setAutoSort(on: Boolean) = update { it.copy(aiAutoSort = on) }
    override fun setSortReels(on: Boolean) = update { it.copy(aiSortReels = on) }

    override fun setModel(job: AiJob, model: String?) = update { s ->
        s.copy(aiModels = if (model == null) s.aiModels - job else s.aiModels + (job to model))
    }

    /** The key is checked here and again by the repository. [onAdded] runs after it was stored, so the screen can clear the field. */
    override fun addKey(nickname: String, secret: String, onAdded: () -> Unit) {
        keyProblem(secret)?.let { notice.value = AiNotice.KeyProblemFound(it); return }
        launchSafely {
            val name = nickname.trim().ifEmpty { "Key ${ui.value.state.keys.size + 1}" }
            when (val r = services.aiKeys.add(provider, name, secret.trim())) {
                is Outcome.Ok -> onAdded()
                is Outcome.Failed -> notice.value = when (r.reason) {
                    Failure.EMPTY_NAME -> AiNotice.KeyProblemFound(KeyProblem.EMPTY)
                    Failure.INVALID_NAME -> AiNotice.KeyProblemFound(KeyProblem.TOO_SHORT)
                    else -> AiNotice.Problem(r.reason)
                }
            }
        }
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
        launchSafely { services.aiKeys.delete(id) }
    }

    override fun testKey(id: Long) {
        if (!testing.compareAndSet(null, id)) return
        result.value = null
        viewModelScope.launch {
            val outcome = try {
                services.ai.testKey(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                KeyTest.Failed(AiStop.ProviderProblem) // never e.message: a provider error could echo a key
            }
            result.value = id to outcome
            testing.value = null
        }
    }

    override fun toggleModels() { saved[MODELS_OPEN] = !(saved.get<Boolean>(MODELS_OPEN) ?: false) }

    override fun refreshModels() {
        if (!refreshing.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                when (val r = services.ai.refreshModels()) {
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
