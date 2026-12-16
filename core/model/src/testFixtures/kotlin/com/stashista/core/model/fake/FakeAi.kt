package com.stashista.core.model.fake

import com.stashista.core.model.AiAnswer
import com.stashista.core.model.AiBatch
import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiJobs
import com.stashista.core.model.AiKeyInfo
import com.stashista.core.model.AiKeyRepository
import com.stashista.core.model.AiStop
import com.stashista.core.model.AiStore
import com.stashista.core.model.Failure
import com.stashista.core.model.KeyState
import com.stashista.core.model.KeyTest
import com.stashista.core.model.ModelList
import com.stashista.core.model.Outcome
import com.stashista.core.model.QueuedAi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** AI keys in memory, in the user's order. Secrets are kept as plain text: this is a test fake. */
class FakeAiKeyRepository : AiKeyRepository {
    private val lock = Any()
    private var lastId = 0L
    private val keys = MutableStateFlow<List<AiKeyInfo>>(emptyList())
    private val secrets = mutableMapOf<Long, String>()
    private val rests = mutableMapOf<Pair<Long, String>, Long>()

    override fun observeAll(): Flow<List<AiKeyInfo>> = keys

    override suspend fun add(provider: String, nickname: String, secret: String): Outcome<Long> = synchronized(lock) {
        if (secret.isBlank()) return Outcome.Failed(Failure.EMPTY_NAME)
        val info = AiKeyInfo(++lastId, provider, nickname, secret.takeLast(4), true, KeyState.OK, null)
        secrets[info.id] = secret
        keys.update { it + info }
        Outcome.Ok(info.id)
    }

    override suspend fun rename(id: Long, nickname: String) = edit(id) { it.copy(nickname = nickname) }
    override suspend fun setEnabled(id: Long, enabled: Boolean) = edit(id) {
        it.copy(enabled = enabled, state = if (it.state == KeyState.NOT_WORKING) KeyState.OK else it.state)
    }
    override suspend fun reorder(ids: List<Long>) =
        keys.update { list -> list.sortedBy { key -> ids.indexOf(key.id).takeIf { it >= 0 } ?: Int.MAX_VALUE } }
    override suspend fun delete(id: Long) = synchronized(lock) {
        secrets.remove(id)
        keys.update { list -> list.filterNot { it.id == id } }
    }

    override suspend fun usable(provider: String, model: String, now: Long): List<Long> = synchronized(lock) {
        keys.value
            .filter { it.provider == provider && it.enabled && it.state == KeyState.OK }
            .filter { (rests[it.id to model] ?: 0) <= now }
            .map { it.id }
    }

    override suspend fun secret(id: Long): Outcome<String> =
        synchronized(lock) { secrets[id] }?.let { Outcome.Ok(it) } ?: Outcome.Failed(Failure.NOT_FOUND)

    override suspend fun rest(id: Long, model: String, until: Long) {
        synchronized(lock) { rests[id to model] = until }
        edit(id) { it.copy(restingUntil = maxOf(it.restingUntil ?: 0, until)) }
    }

    override suspend fun markNotWorking(id: Long) = edit(id) { it.copy(state = KeyState.NOT_WORKING) }

    private fun edit(id: Long, change: (AiKeyInfo) -> AiKeyInfo) =
        keys.update { list -> list.map { if (it.id == id) change(it) else it } }
}

/** Cache, daily counts, model lists and the AI queue in memory. */
class FakeAiStore(private val now: () -> Long = System::currentTimeMillis) : AiStore {
    private class Row(val item: AiItem, val job: AiJob, val attempts: Int, val notBefore: Long, val addedAt: Long)

    private val lock = Any()
    private val cache = LinkedHashMap<List<Any>, String>() // oldest first, like created_at
    private val requests = MutableStateFlow<Map<Pair<String, String>, Int>>(emptyMap())
    private val tokens = mutableMapOf<Pair<String, String>, Int>()
    private val modelLists = mutableMapOf<String, ModelList>()
    private val queue = mutableMapOf<Pair<Long, AiJob>, Row>()

    override suspend fun cached(key: String, job: AiJob, promptVersion: Int, models: List<String>) =
        synchronized(lock) {
            cache.entries.reversed().firstOrNull { (k, _) -> k[0] == key && k[1] == job && k[2] == promptVersion && k[3] in models }?.value
        }

    override suspend fun putCached(key: String, job: AiJob, promptVersion: Int, model: String, answer: String) =
        synchronized(lock) {
            val id = listOf(key, job, promptVersion, model)
            cache.remove(id) // a rewrite is the newest again
            cache[id] = answer
        }

    override suspend fun tryUseRequest(day: String, provider: String, limit: Int): Boolean = synchronized(lock) {
        val used = requests.value[day to provider] ?: 0
        if (used >= limit) return false
        requests.update { it + ((day to provider) to used + 1) }
        true
    }

    override suspend fun addTokens(day: String, provider: String, tokens: Int) =
        synchronized(lock) { this.tokens[day to provider] = (this.tokens[day to provider] ?: 0) + tokens }

    override fun observeRequests(day: String): Flow<Int> =
        requests.map { map -> map.filterKeys { it.first == day }.values.sum() }.distinctUntilChanged()

    override suspend fun models(provider: String) = synchronized(lock) { modelLists[provider] }
    override suspend fun putModels(provider: String, list: ModelList) =
        synchronized(lock) { modelLists[provider] = list }

    override suspend fun enqueue(item: AiItem, job: AiJob) = synchronized(lock) {
        // Same rule as the database: a link already waiting keeps its place and attempts; its text is refreshed.
        val old = queue[item.linkId to job]
        queue[item.linkId to job] = if (old == null) Row(item, job, attempts = 0, notBefore = 0, addedAt = now()) else Row(item, job, old.attempts, old.notBefore, old.addedAt)
    }

    override suspend fun nextBatch(job: AiJob, limit: Int, now: Long): List<QueuedAi> = synchronized(lock) {
        queue.values.filter { it.job == job && it.notBefore <= now }.sortedBy { it.addedAt }.take(limit)
            .map { QueuedAi(it.item, it.job, it.attempts) }
    }

    override suspend fun finish(linkIds: Collection<Long>, job: AiJob) =
        synchronized(lock) { linkIds.forEach { queue.remove(it to job) } }

    override suspend fun retryAfter(linkIds: Collection<Long>, job: AiJob, until: Long, countsAsAttempt: Boolean) =
        synchronized(lock) {
            linkIds.forEach { id ->
                val row = queue[id to job] ?: return@forEach
                queue[id to job] = Row(row.item, job, row.attempts + if (countsAsAttempt) 1 else 0, until, row.addedAt)
            }
        }

    override suspend fun wake(job: AiJob, now: Long) = synchronized(lock) {
        queue.replaceAll { _, r -> if (r.job == job && r.notBefore > now) Row(r.item, r.job, r.attempts, now, r.addedAt) else r }
    }

    override suspend fun nextDue(): Long? = synchronized(lock) { queue.values.minOfOrNull { it.notBefore } }
}

/** Answers what a test puts in [answers]; [stop] is returned with every batch. Never calls a provider. */
class FakeAiJobs : AiJobs {
    override val ready = MutableStateFlow(false)
    val answers = mutableMapOf<Long, AiAnswer>()
    var stop: AiStop? = null
    var keyTest: KeyTest = KeyTest.Works("fake-model", "ok")
    var models: Outcome<List<String>> = Outcome.Ok(listOf("fake-model"))
    val runs = mutableListOf<Pair<AiJob, List<AiItem>>>()

    override suspend fun run(job: AiJob, items: List<AiItem>, knownFolders: List<String>, fresh: Boolean): AiBatch {
        runs += job to items
        return AiBatch(items.mapNotNull { item -> answers[item.linkId]?.let { item.linkId to it } }.toMap(), stop)
    }

    /** Secrets that were tested or used to refresh models, to check what the screen sent. */
    val testedSecrets = mutableListOf<String>()
    val refreshSecrets = mutableListOf<String?>()
    var secretTest: KeyTest? = null // null = same as [keyTest]

    override suspend fun testKey(keyId: Long) = keyTest
    override suspend fun testSecret(secret: String): KeyTest { testedSecrets += secret; return secretTest ?: keyTest }
    override suspend fun refreshModels(secret: String?): Outcome<List<String>> { refreshSecrets += secret; return models }
}
