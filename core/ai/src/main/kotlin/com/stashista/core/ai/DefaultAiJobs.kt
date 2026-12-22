// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.core.ai

import com.stashista.core.model.AiAnswer
import com.stashista.core.model.AiBatch
import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiJobs
import com.stashista.core.model.AiKeyChoice
import com.stashista.core.model.AiKeyInfo
import com.stashista.core.model.AiKeyRepository
import com.stashista.core.model.AiProvider
import com.stashista.core.model.AiReach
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
import com.stashista.core.model.mayUseAi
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
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * The only caller of an [AiProvider]. It alone checks the switch, the keys, the daily limit and the cache (PLAN 4.5).
 * Nothing here runs by itself: the caller decides when to ask, and never at start-up or when a screen opens.
 *
 * No link goes to a company the person has not agreed to ([mayUseAi]), whichever key it would be.
 *
 * The person's own keys go first, company by company in the order of the keys. Only when they give no answer, or there are none,
 * [builtIn] is asked. [provider] is Groq, the only company whose list of models is read; [providerOf] makes the client of any key.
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
    builtInKeys: List<CompanyKey> = emptyList(),
    notes: AiNotes = MemoryNotes(),
    random: Random = Random.Default,
    private val providerOf: (CompanyKey) -> AiProvider = { provider },
) : AiJobs {

    private var lastListTry: Long? = null
    private val paces = AiService.entries.associateWith { Pace(it, now) }
    private val builtIn = BuiltInAi(builtInKeys, notes, now, today, random, providerOf)

    override val keyChoices = AiService.entries.map { AiKeyChoice(it.id, it.companies.first(), it.keyPageUrl, it.needsAccount, it.keyPrefix, it.companies, it.consentNote) }

    /** Groq is always named; the others when this build or this phone has a key for them. Switched-off keys count: they can come back. */
    override val reach: Flow<AiReach> = keys.observeAll().map { list ->
        val own = list.mapNotNull { AiService.byId(it.provider) }.flatMap { it.companies }
        AiReach((AiService.GROQ.companies + builtIn.names + own).distinct(), BUILT_IN_LINKS_A_DAY.takeIf { builtIn.available })
    }.distinctUntilChanged()

    override val ready: Flow<Boolean> =
        combine(settings.settings, keys.observeAll()) { s, list ->
            s?.aiOn == true && (builtIn.any { s.mayUseAi(it.companies) } || ownServices(list).any { s.mayUseAi(it.companies) })
        }.distinctUntilChanged()

    /** Companies with a key that may be tried, in the person's order. */
    private fun ownServices(list: List<AiKeyInfo>) =
        list.filter { it.enabled && it.state == KeyState.OK }.mapNotNull { AiService.byId(it.provider) }.distinct()

    override suspend fun run(job: AiJob, items: List<AiItem>, knownFolders: List<String>, fresh: Boolean): AiBatch {
        if (job == AiJob.TEST) return AiBatch(emptyMap()) // the key test has its own entry point
        val s = settings.settings.value ?: AppSettings()
        if (!s.aiOn) return AiBatch(emptyMap(), AiStop.SwitchedOff)
        val batch = items.take(AiPrompts.MAX_ITEMS)
        if (batch.isEmpty()) return AiBatch(emptyMap())
        // The only place where links are sent from: companies without a yes are dropped here.
        val allowed = { service: AiService -> s.mayUseAi(service.companies) }
        val own = ownServices(keys.observeAll().first()).filter(allowed)
        val shared = builtIn.any(allowed)
        if (own.isEmpty() && !shared) return AiBatch(emptyMap(), AiStop.NoKey)

        // A price is read from the page as it is today, so only sorting answers are cached.
        val useCache = job == AiJob.SORT
        val known = modelsFor(job, s, refresh = false).take(ModelPick.maxModels(job)) + AiService.entries.flatMap { it.models }
        val answers = HashMap<Long, AiAnswer>()
        val todo = ArrayList<AiItem>()
        for (item in batch) {
            val hit = if (fresh || !useCache) null else store.cached(cacheKey(item), job, AiPrompts.VERSION, known)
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

        var ask = Asked(emptyMap(), null, AiStop.NoKey)
        for (service in own) {
            if (!ask.goOn) break
            // Groq's list is read only when there is something to ask.
            val models = if (service == AiService.GROQ) modelsFor(job, s, refresh = true) else service.models
            ask = ask.then(ask(service, job, todo, knownFolders, models, s))
        }
        if (shared && ask.goOn) {
            ask = ask.then(builtIn.ask(job, todo, knownFolders, allowed, { count(s, it) }) { p, tokens -> store.addTokens(today(), p.id, tokens) })
        }
        ask.checked.forEach { (n, checked) ->
            val item = todo[n - 1]
            answers[item.linkId] = checked.answer
            if (useCache) store.putCached(cacheKey(item), job, AiPrompts.VERSION, ask.model.orEmpty(), checked.raw.take(4_000))
        }
        // A stop only matters when something is still missing; links with an answer are done.
        return AiBatch(answers, ask.stop.takeIf { answers.size < batch.size }, todo.drop(ask.sent).map { it.linkId }.toSet())
    }

    /** Models in order, keys in order, until one answer is usable. Every send is counted before it is made. */
    private suspend fun ask(service: AiService, job: AiJob, items: List<AiItem>, folders: List<String>, models: List<String>, s: AppSettings): Asked {
        val pace = paces.getValue(service)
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
            keyLoop@ for (id in keys.usable(service.id, model, now())) {
                val key = (keys.secret(id) as? Outcome.Ok)?.value?.let { CompanyKey.of(service, it) }
                if (key == null) {
                    secretLost = true
                    continue
                }
                val company = client(key)
                var retried = false
                while (true) {
                    if (sent >= MAX_SENDS) break@models // a bad day for the provider: stop and let the caller wait
                    val tokens = Pace.estimate(request)
                    val slot = pace.book(model, tokens)
                    if (slot == null) { // too much in this minute: another model has its own limit
                        val free = pace.freeAt(model, tokens)
                        earliestRest = minOf(earliestRest ?: free, free)
                        break@keyLoop
                    }
                    if (!count(s, company)) return Asked(emptyMap(), null, AiStop.DailyLimit)
                    sent++
                    val reply = company.complete(key.secret, request) { count(s, company) }
                    pace.done(slot, reply)
                    when (val r = reply) {
                        is AiReply.Ok -> {
                            store.addTokens(today(), service.id, r.value.tokens)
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
                        AiReply.ServerError, AiReply.Forbidden -> { // forbidden without naming the key may be the network: the person's key stays on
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
            sent == 0 -> noRequestStop(service, secretLost) // nothing was asked: the link must not lose an attempt
            unavailable && !answered -> {
                if (service == AiService.GROQ) markListStale() // no model of the list answered: read the list again next time
                AiStop.ProviderProblem
            }
            else -> null // answered, but nothing usable: the caller counts an attempt
        }
        return Asked(emptyMap(), null, stop)
    }

    private fun client(key: CompanyKey) = if (key.service == AiService.GROQ) provider else providerOf(key)

    private suspend fun noRequestStop(service: AiService, secretLost: Boolean): AiStop {
        if (secretLost) return AiStop.NoKey
        val usable = keys.observeAll().first().filter { it.provider == service.id && it.enabled && it.state == KeyState.OK }
        val rests = usable.mapNotNull { it.restingUntil }.filter { it > now() }
        return if (usable.isNotEmpty()) AiStop.Resting(rests.minOrNull() ?: (now() + DEFAULT_REST_MS)) else AiStop.NoKey
    }

    private suspend fun markListStale() {
        lastListTry = null
        store.models(provider.id)?.let { store.putModels(provider.id, it.copy(checkedAt = 0)) }
    }

    /** The limit the person set is for all companies together, but the store counts per company. */
    private suspend fun count(s: AppSettings, company: AiProvider) =
        store.observeRequests(today()).first() < s.aiDailyLimit && store.tryUseRequest(today(), company.id, s.aiDailyLimit)

    private suspend fun modelsFor(job: AiJob, s: AppSettings, refresh: Boolean): List<String> {
        if (refresh && ModelPick.listDue(store.models(provider.id), lastListTry, now())) refreshModels()
        val order = ModelPick.order(job, store.models(provider.id)?.models.orEmpty())
        val chosen = s.aiModels[job]
        return if (chosen == null) order else listOf(chosen) + order.filter { it != chosen }
    }

    // A cached answer fits only the same questions: the reel flag and the optional parts change what is asked.
    private fun cacheKey(i: AiItem) = "${i.canonicalKey}|${if (i.isReel) "r" else ""}${if (i.wantsShopRange) "s" else ""}${if (i.wantsCreator) "c" else ""}"

    override suspend fun testKey(keyId: Long): KeyTest {
        val service = keys.observeAll().first().firstOrNull { it.id == keyId }?.let { AiService.byId(it.provider) } ?: return KeyTest.Failed(null)
        val secret = (keys.secret(keyId) as? Outcome.Ok)?.value ?: return KeyTest.Failed(null)
        return test(service, secret, keyId)
    }

    /** A typed key that is not saved: nothing is stored, cached or marked; the AI switch does not matter. */
    override suspend fun testSecret(secret: String): KeyTest = test(AiService.GROQ, secret, null)

    override suspend fun testSecret(provider: String, secret: String): KeyTest =
        AiService.byId(provider)?.let { test(it, secret, null) } ?: KeyTest.Failed(null)

    /** Refreshes the list (Groq), then one tiny request per model until one answers. [keyId] null = a typed key: never marked or rested. */
    private suspend fun test(service: AiService, secret: String, keyId: Long?): KeyTest {
        val s = settings.settings.value ?: AppSettings()
        val key = CompanyKey.of(service, secret) ?: return KeyTest.Failed(null)
        val company = client(key)
        val groq = service == AiService.GROQ
        if (groq && loadModels(secret) == AiReply.KeyRejected) { // the list call is free, and a bad key fails it first
            keyId?.let { keys.markNotWorking(it) }
            return KeyTest.Failed(null)
        }
        val models = if (groq) modelsFor(AiJob.TEST, s, refresh = false) else service.models
        var skipped: String? = null
        for (model in models.take(ModelPick.maxModels(AiJob.TEST))) {
            if (!count(s, company)) return KeyTest.Failed(AiStop.DailyLimit)
            val request = AiRequest(
                model, "Answer in one word.", "Reply with the single word: OK",
                ModelPick.maxTokens(AiJob.TEST, model), ModelPick.jsonMode(AiJob.TEST), ModelPick.temperature(AiJob.TEST),
            )
            when (val r = company.complete(key.secret, request) { count(s, company) }) {
                is AiReply.Ok -> {
                    store.addTokens(today(), service.id, r.value.tokens)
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
                AiReply.ServerError, AiReply.Forbidden -> return KeyTest.Failed(AiStop.ProviderProblem)
                AiReply.ModelUnavailable -> if (skipped == null) skipped = model
                AiReply.BadAnswer -> Unit // try the next model
            }
        }
        return KeyTest.Failed(AiStop.ProviderProblem)
    }

    override suspend fun refreshModelsOf(provider: String, secret: String?): Outcome<List<String>> = when (val service = AiService.byId(provider)) {
        null -> Outcome.Failed(Failure.NOT_FOUND)
        AiService.GROQ -> refreshModels(secret)
        else -> Outcome.Ok(service.models) // OpenRouter's list is mostly paid models, and Cloudflare documents no list for this address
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

/**
 * The checked answers by item number, the model that gave them, and why anything is missing (null = it was answered but unusable).
 * Only the first [sent] items were in the request.
 */
internal class Asked(val checked: Map<Int, AiAnswerCheck.Checked>, val model: String?, val stop: AiStop?, val sent: Int = Int.MAX_VALUE) {
    /** Nothing yet, and another key may help. Not after a page no model could read, no internet, or the limit the person set. */
    val goOn get() = checked.isEmpty() && (stop is AiStop.Resting || stop == AiStop.NoKey || stop == AiStop.ProviderProblem)

    /** [next] was asked after this one gave nothing. If something is still missing, the wait ends when the first of them is free. */
    fun then(next: Asked): Asked {
        val mine = (stop as? AiStop.Resting)?.until ?: return next
        val theirs = next.stop ?: return next
        return Asked(next.checked, next.model, AiStop.Resting(minOf(mine, (theirs as? AiStop.Resting)?.until ?: mine)), next.sent)
    }
}

/** Forgets everything with the process; the app passes one that keeps it. */
private class MemoryNotes : AiNotes {
    private val values = ConcurrentHashMap<String, Long>()
    override fun get(name: String) = values[name] ?: 0
    override fun put(name: String, value: Long) { values[name] = value }
}
