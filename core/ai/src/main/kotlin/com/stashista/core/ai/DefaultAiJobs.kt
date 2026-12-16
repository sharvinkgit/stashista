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
import com.stashista.core.model.aiDay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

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
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val today: () -> String = { aiDay(Instant.ofEpochMilli(now()), zone) },
    private val pause: suspend (Long) -> Unit = { delay(it) },
) : AiJobs {

    private var lastListTry: Long? = null

    override val ready: Flow<Boolean> =
        combine(settings.settings, keys.observeAll()) { s, list ->
            s?.aiOn == true && list.any { it.provider == provider.id && it.enabled && it.state == KeyState.OK }
        }.distinctUntilChanged()

    override suspend fun run(job: AiJob, items: List<AiItem>, knownFolders: List<String>, fresh: Boolean): AiBatch {
        if (job == AiJob.TEST) return AiBatch(emptyMap()) // the key test has its own entry point
        val s = settings.settings.value ?: AppSettings()
        if (!s.aiOn) return AiBatch(emptyMap(), AiStop.SwitchedOff)
        val batch = items.take(AiPrompts.MAX_ITEMS)
        if (batch.isEmpty()) return AiBatch(emptyMap())
        if (!keys.hasKey()) return AiBatch(emptyMap(), AiStop.NoKey)

        // A price is read from the page as it is today, so only sorting answers are cached.
        val useCache = job == AiJob.SORT
        var models = modelsFor(job, s, refresh = false)
        val answers = HashMap<Long, AiAnswer>()
        val todo = ArrayList<AiItem>()
        for (item in batch) {
            val hit = if (fresh || !useCache) null else store.cached(cacheKey(item), job, AiPrompts.VERSION, models.take(ModelPick.maxModels(job)))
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

        models = modelsFor(job, s, refresh = true) // the list is read only when there is something to ask
        val ask = ask(job, todo, knownFolders, models, s)
        ask.checked.forEach { (n, checked) ->
            val item = todo[n - 1]
            answers[item.linkId] = checked.answer
            if (useCache) store.putCached(cacheKey(item), job, AiPrompts.VERSION, ask.model.orEmpty(), checked.raw.take(4_000))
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
        var secretLost = false
        var unavailable = false
        var answered = false // the provider replied with a chat answer, even an unusable one
        var sent = 0
        models@ for (model in models.take(ModelPick.maxModels(job))) {
            val request = AiRequest(
                model, system, user, ModelPick.maxTokens(job, model, items.size), ModelPick.jsonMode(job), ModelPick.temperature(job),
            )
            keyLoop@ for (id in keys.usable(provider.id, model, now())) {
                val secret = (keys.secret(id) as? Outcome.Ok)?.value
                if (secret == null) {
                    secretLost = true
                    continue
                }
                var retried = false
                while (true) {
                    if (sent >= MAX_SENDS) break@models // a bad day for the provider: stop and let the caller wait
                    if (!count(s)) return Asked(emptyMap(), null, AiStop.DailyLimit)
                    sent++
                    when (val r = provider.complete(secret, request) { count(s) }) {
                        is AiReply.Ok -> {
                            store.addTokens(today(), provider.id, r.value.tokens)
                            answered = true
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
                        AiReply.ModelUnavailable -> {
                            unavailable = true
                            break@keyLoop
                        }
                        AiReply.Offline -> return Asked(emptyMap(), null, AiStop.Offline)
                        AiReply.BadAnswer -> {
                            answered = true
                            break@keyLoop
                        }
                    }
                }
            }
        }
        val stop = when {
            earliestRest != null -> AiStop.Resting(earliestRest)
            serverProblem -> AiStop.ProviderProblem
            rejected -> AiStop.NoKey
            sent == 0 -> noRequestStop(secretLost) // nothing was asked: the link must not lose an attempt
            unavailable && !answered -> {
                markListStale() // no model of the list answered: read the list again next time
                AiStop.ProviderProblem
            }
            else -> null // answered, but nothing usable: the caller counts an attempt
        }
        return Asked(emptyMap(), null, stop)
    }

    private suspend fun noRequestStop(secretLost: Boolean): AiStop {
        if (secretLost) return AiStop.NoKey
        val rests = keys.observeAll().first()
            .filter { it.provider == provider.id && it.enabled && it.state == KeyState.OK }
            .mapNotNull { it.restingUntil }.filter { it > now() }
        return if (keys.hasKey()) AiStop.Resting(rests.minOrNull() ?: (now() + DEFAULT_REST_MS)) else AiStop.NoKey
    }

    private suspend fun markListStale() {
        lastListTry = null
        store.models(provider.id)?.let { store.putModels(provider.id, it.copy(checkedAt = 0)) }
    }

    private suspend fun count(s: AppSettings) = store.tryUseRequest(today(), provider.id, s.aiDailyLimit)

    private suspend fun AiKeyRepository.hasKey() =
        observeAll().first().any { it.provider == provider.id && it.enabled && it.state == KeyState.OK }

    private suspend fun modelsFor(job: AiJob, s: AppSettings, refresh: Boolean): List<String> {
        if (refresh && ModelPick.listDue(store.models(provider.id), lastListTry, now())) refreshModels()
        val order = ModelPick.order(job, store.models(provider.id)?.models.orEmpty())
        val chosen = s.aiModels[job]
        return if (chosen == null) order else listOf(chosen) + order.filter { it != chosen }
    }

    // A cached answer fits only the same questions: the reel flag and the optional parts change what is asked.
    private fun cacheKey(i: AiItem) = "${i.canonicalKey}|${if (i.isReel) "r" else ""}${if (i.wantsShopRange) "s" else ""}${if (i.wantsCreator) "c" else ""}"

    override suspend fun testKey(keyId: Long): KeyTest {
        val secret = (keys.secret(keyId) as? Outcome.Ok)?.value ?: return KeyTest.Failed(null)
        return test(secret, keyId)
    }

    /** A typed key that is not saved: nothing is stored, cached or marked; the AI switch does not matter. */
    override suspend fun testSecret(secret: String): KeyTest = test(secret, null)

    /** Refreshes the list, then one tiny request per model until one answers. [keyId] null = a typed key: never marked or rested. */
    private suspend fun test(secret: String, keyId: Long?): KeyTest {
        val s = settings.settings.value ?: AppSettings()
        if (loadModels(secret) == AiReply.KeyRejected) { // the list call is free, and a bad key fails it first
            keyId?.let { keys.markNotWorking(it) }
            return KeyTest.Failed(null)
        }
        var skipped: String? = null
        for (model in modelsFor(AiJob.TEST, s, refresh = false).take(ModelPick.maxModels(AiJob.TEST))) {
            if (!count(s)) return KeyTest.Failed(AiStop.DailyLimit)
            val request = AiRequest(
                model, "Answer in one word.", "Reply with the single word: OK",
                ModelPick.maxTokens(AiJob.TEST, model), ModelPick.jsonMode(AiJob.TEST), ModelPick.temperature(AiJob.TEST),
            )
            when (val r = provider.complete(secret, request) { count(s) }) {
                is AiReply.Ok -> {
                    store.addTokens(today(), provider.id, r.value.tokens)
                    return KeyTest.Works(model, AiPrompts.clean(r.value.text).take(40), skipped)
                }
                is AiReply.RateLimited -> {
                    keyId?.let { keys.rest(it, model, r.until) }
                    return KeyTest.Failed(AiStop.Resting(r.until))
                }
                AiReply.KeyRejected -> {
                    keyId?.let { keys.markNotWorking(it) }
                    return KeyTest.Failed(null)
                }
                AiReply.Offline -> return KeyTest.Failed(AiStop.Offline)
                AiReply.ServerError -> return KeyTest.Failed(AiStop.ProviderProblem)
                AiReply.ModelUnavailable -> if (skipped == null) skipped = model
                AiReply.BadAnswer -> Unit // try the next model
            }
        }
        return KeyTest.Failed(AiStop.ProviderProblem)
    }

    override suspend fun refreshModels(secret: String?): Outcome<List<String>> {
        val saved = keys.observeAll().first().filter { it.provider == provider.id && it.enabled && it.state == KeyState.OK }
        // The typed key goes first; saved keys follow. A rejected saved key is marked, a typed one never is.
        val candidates = listOfNotNull(secret?.let { null to it }) +
            saved.mapNotNull { k -> (keys.secret(k.id) as? Outcome.Ok)?.value?.let { k.id to it } }
        if (candidates.isEmpty()) return Outcome.Failed(if (saved.isEmpty()) Failure.NOT_FOUND else Failure.SECRET_LOST)
        var failure = Failure.NOT_FOUND
        for ((id, key) in candidates) {
            when (val r = loadModels(key)) {
                is AiReply.Ok -> return Outcome.Ok(r.value)
                AiReply.Offline -> return Outcome.Failed(Failure.OFFLINE)
                AiReply.KeyRejected -> id?.let { keys.markNotWorking(it) }
                else -> failure = Failure.TIMEOUT
            }
        }
        return Outcome.Failed(failure)
    }

    /** Asks the provider for its models and keeps the list. Free of the daily count: it is not a chat request. */
    private suspend fun loadModels(secret: String): AiReply<List<String>> {
        lastListTry = now()
        val reply = provider.listModels(secret)
        if (reply is AiReply.Ok) store.putModels(provider.id, ModelList(reply.value, now()))
        return reply
    }

    private companion object {
        const val RETRY_DELAY_MS = 2_000L
        const val DEFAULT_REST_MS = 60_000L
        const val MAX_SENDS = 6 // two models with a retry each, and a spare: never a long loop against a failing provider
    }
}
