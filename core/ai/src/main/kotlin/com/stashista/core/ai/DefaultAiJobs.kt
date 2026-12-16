package com.stashista.core.ai

import com.stashista.core.model.AiAnswer
import com.stashista.core.model.AiBatch
import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiJobs
import com.stashista.core.model.AiKeyRepository
import com.stashista.core.model.AiProvider
import com.stashista.core.model.AiReply
import com.stashista.core.model.AiRequest
import com.stashista.core.model.AiStop
import com.stashista.core.model.AiStore
import com.stashista.core.model.AppSettings
import com.stashista.core.model.Failure
import com.stashista.core.model.KeyState
import com.stashista.core.model.KeyTest
import com.stashista.core.model.ModelList
import com.stashista.core.model.Outcome
import com.stashista.core.model.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate

/**
 * The only caller of an [AiProvider]. It alone checks the switch, the keys, the daily limit and the cache (PLAN 4.5).
 * Nothing here runs by itself: the caller decides when to ask, and never at start-up or when a screen opens.
 */
class DefaultAiJobs(
    private val provider: AiProvider,
    private val keys: AiKeyRepository,
    private val store: AiStore,
    private val settings: SettingsRepository,
    private val now: () -> Long = System::currentTimeMillis,
    private val today: () -> String = { LocalDate.now().toString() },
    private val pause: suspend (Long) -> Unit = { delay(it) },
) : AiJobs {

    private var lastListTry: Long? = null

    override val ready: Flow<Boolean> =
        combine(settings.settings, keys.observeAll()) { s, list ->
            s?.aiOn == true && list.any { it.provider == provider.id && it.enabled && it.state == KeyState.OK }
        }.distinctUntilChanged()

    override suspend fun run(job: AiJob, items: List<AiItem>, knownFolders: List<String>, fresh: Boolean): AiBatch {
        val s = settings.settings.value ?: AppSettings()
        if (!s.aiOn) return AiBatch(emptyMap(), AiStop.SwitchedOff)
        val batch = items.take(AiPrompts.MAX_ITEMS)
        if (batch.isEmpty()) return AiBatch(emptyMap())
        if (!keys.hasKey()) return AiBatch(emptyMap(), AiStop.NoKey)

        val models = modelsFor(job, s)
        val answers = HashMap<Long, AiAnswer>()
        val todo = ArrayList<AiItem>()
        for (item in batch) {
            val hit = if (fresh) null else store.cached(cacheKey(item), job, AiPrompts.VERSION, models.take(ModelPick.maxModels(job)))
            val cached = hit?.let { raw ->
                try {
                    AiAnswerCheck.checkOne(job, JSONObject(raw), item, knownFolders)
                } catch (e: JSONException) {
                    null // a damaged or outdated cache row is not trusted
                }
            }
            if (cached != null) answers[item.linkId] = cached else todo += item
        }
        if (todo.isEmpty()) return AiBatch(answers)

        val ask = ask(job, todo, knownFolders, models, s)
        ask.checked.forEach { (n, checked) ->
            val item = todo[n - 1]
            answers[item.linkId] = checked.answer
            store.putCached(cacheKey(item), job, AiPrompts.VERSION, ask.model.orEmpty(), checked.raw.take(4_000))
        }
        // A stop only matters when something is still missing; links with an answer are done.
        return AiBatch(answers, ask.stop.takeIf { answers.size < batch.size })
    }

    private class Asked(val checked: Map<Int, AiAnswerCheck.Checked>, val model: String?, val stop: AiStop?)

    /** Models in order, keys in order, until one answer is usable. Every send is counted before it is made. */
    private suspend fun ask(job: AiJob, items: List<AiItem>, folders: List<String>, models: List<String>, s: AppSettings): Asked {
        val system = AiPrompts.system(job)
        val user = AiPrompts.user(job, items, folders)
        var earliestRest: Long? = null
        var serverProblem = false
        var rejected = false
        for (model in models.take(ModelPick.maxModels(job))) {
            val request = AiRequest(
                model, system, user, ModelPick.maxTokens(job, model, items.size), ModelPick.jsonMode(job), ModelPick.temperature(job),
            )
            keyLoop@ for (id in keys.usable(provider.id, model, now())) {
                val secret = (keys.secret(id) as? Outcome.Ok)?.value ?: continue
                var retried = false
                while (true) {
                    if (!count(s)) return Asked(emptyMap(), null, AiStop.DailyLimit)
                    when (val r = provider.complete(secret, request) { count(s) }) {
                        is AiReply.Ok -> {
                            store.addTokens(today(), provider.id, r.value.tokens)
                            val checked = AiAnswerCheck.check(job, r.value.text, items, folders)
                            if (checked.isNotEmpty()) return Asked(checked, model, null)
                            break@keyLoop // an unusable answer: another model may do better
                        }
                        is AiReply.RateLimited -> {
                            keys.rest(id, model, r.until)
                            earliestRest = minOf(earliestRest ?: r.until, r.until)
                            continue@keyLoop
                        }
                        AiReply.KeyRejected -> {
                            keys.markNotWorking(id)
                            rejected = true
                            continue@keyLoop
                        }
                        AiReply.ServerError -> {
                            serverProblem = true
                            if (retried) break@keyLoop
                            retried = true
                            pause(RETRY_DELAY_MS)
                        }
                        AiReply.ModelUnavailable -> break@keyLoop
                        AiReply.Offline -> return Asked(emptyMap(), null, AiStop.Offline)
                        AiReply.BadAnswer -> break@keyLoop
                    }
                }
            }
        }
        val stop = when {
            earliestRest != null -> AiStop.Resting(earliestRest)
            serverProblem -> AiStop.ProviderProblem
            rejected || !keys.hasKey() -> AiStop.NoKey
            else -> null // answered, but nothing usable: the caller counts an attempt
        }
        return Asked(emptyMap(), null, stop)
    }

    private suspend fun count(s: AppSettings) = store.tryUseRequest(today(), provider.id, s.aiDailyLimit)

    private suspend fun AiKeyRepository.hasKey() =
        observeAll().first().any { it.provider == provider.id && it.enabled && it.state == KeyState.OK }

    private suspend fun modelsFor(job: AiJob, s: AppSettings): List<String> {
        val list = store.models(provider.id)
        if (ModelPick.listDue(list, lastListTry, now())) refreshModels()
        val order = ModelPick.order(job, (store.models(provider.id) ?: list)?.models.orEmpty())
        val chosen = s.aiModels[job]
        return if (chosen == null) order else listOf(chosen) + order.filter { it != chosen }
    }

    // A cached answer fits only the same questions: the reel flag and the optional parts change what is asked.
    private fun cacheKey(i: AiItem) = "${i.canonicalKey}|${if (i.isReel) "r" else ""}${if (i.wantsShopRange) "s" else ""}${if (i.wantsCreator) "c" else ""}"

    override suspend fun testKey(keyId: Long): KeyTest {
        val secret = (keys.secret(keyId) as? Outcome.Ok)?.value ?: return KeyTest.Failed(null)
        val s = settings.settings.value ?: AppSettings()
        refreshModels(secret)
        for (model in modelsFor(AiJob.TEST, s).take(ModelPick.maxModels(AiJob.TEST))) {
            if (!count(s)) return KeyTest.Failed(AiStop.DailyLimit)
            val request = AiRequest(
                model, "Answer in one word.", "Reply with the single word: OK",
                ModelPick.maxTokens(AiJob.TEST, model), ModelPick.jsonMode(AiJob.TEST), ModelPick.temperature(AiJob.TEST),
            )
            when (val r = provider.complete(secret, request) { count(s) }) {
                is AiReply.Ok -> {
                    store.addTokens(today(), provider.id, r.value.tokens)
                    return KeyTest.Works(model, AiPrompts.clean(r.value.text).take(40))
                }
                is AiReply.RateLimited -> {
                    keys.rest(keyId, model, r.until)
                    return KeyTest.Failed(AiStop.Resting(r.until))
                }
                AiReply.KeyRejected -> {
                    keys.markNotWorking(keyId)
                    return KeyTest.Failed(null)
                }
                AiReply.Offline -> return KeyTest.Failed(AiStop.Offline)
                AiReply.ServerError -> return KeyTest.Failed(AiStop.ProviderProblem)
                AiReply.ModelUnavailable, AiReply.BadAnswer -> Unit // try the next model
            }
        }
        return KeyTest.Failed(AiStop.ProviderProblem)
    }

    override suspend fun refreshModels(): Outcome<List<String>> {
        val id = keys.observeAll().first().firstOrNull { it.provider == provider.id && it.enabled && it.state == KeyState.OK }?.id
            ?: return Outcome.Failed(Failure.NOT_FOUND)
        val secret = (keys.secret(id) as? Outcome.Ok)?.value ?: return Outcome.Failed(Failure.SECRET_LOST)
        return refreshModels(secret, id)
    }

    private suspend fun refreshModels(secret: String, keyId: Long? = null): Outcome<List<String>> {
        lastListTry = now()
        return when (val r = provider.listModels(secret)) {
            is AiReply.Ok -> {
                store.putModels(provider.id, ModelList(r.value, now()))
                Outcome.Ok(r.value)
            }
            AiReply.Offline -> Outcome.Failed(Failure.OFFLINE)
            AiReply.KeyRejected -> {
                keyId?.let { keys.markNotWorking(it) }
                Outcome.Failed(Failure.NOT_FOUND)
            }
            else -> Outcome.Failed(Failure.TIMEOUT)
        }
    }

    private companion object {
        const val RETRY_DELAY_MS = 2_000L
    }
}
