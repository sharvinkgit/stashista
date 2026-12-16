package com.stashista.core.model

import kotlinx.coroutines.flow.Flow

// Storage for the AI parts, implemented in :core:data.

enum class KeyState { OK, NOT_WORKING, UNREADABLE }

data class AiKeyInfo(
    val id: Long,
    val provider: String,
    val nickname: String,
    val last4: String,
    val enabled: Boolean,
    val state: KeyState,
    val restingUntil: Long?,
)

interface AiKeyRepository {
    fun observeAll(): Flow<List<AiKeyInfo>> // in the user's order
    suspend fun add(provider: String, nickname: String, secret: String): Outcome<Long>
    suspend fun rename(id: Long, nickname: String)
    suspend fun setEnabled(id: Long, enabled: Boolean) // also clears NOT_WORKING
    suspend fun reorder(ids: List<Long>)
    suspend fun delete(id: Long)
    suspend fun usable(provider: String, model: String, now: Long): List<Long>
    suspend fun secret(id: Long): Outcome<String>
    suspend fun rest(id: Long, model: String, until: Long)
    suspend fun markNotWorking(id: Long)
}

data class ModelList(val models: List<String>, val checkedAt: Long)

data class QueuedAi(val item: AiItem, val job: AiJob, val attempts: Int)

interface AiStore {
    /** Looks for an answer from any of [models], so a fallback answer is reused too. */
    suspend fun cached(key: String, job: AiJob, promptVersion: Int, models: List<String>): String?
    suspend fun putCached(key: String, job: AiJob, promptVersion: Int, model: String, answer: String)
    suspend fun tryUseRequest(day: String, provider: String, limit: Int): Boolean // counted before sending
    suspend fun addTokens(day: String, provider: String, tokens: Int)
    fun observeRequests(day: String): Flow<Int>
    suspend fun models(provider: String): ModelList?
    suspend fun putModels(provider: String, list: ModelList)
    suspend fun enqueue(item: AiItem, job: AiJob) // one row per link and job
    suspend fun nextBatch(job: AiJob, limit: Int, now: Long): List<QueuedAi>
    suspend fun finish(linkIds: Collection<Long>, job: AiJob)
    suspend fun retryAfter(linkIds: Collection<Long>, job: AiJob, until: Long, countsAsAttempt: Boolean)
    suspend fun nextDue(): Long? // earliest not_before, to plan the next run
    /** Makes every waiting row of [job] due at [now]: AI was switched on or a key added, so nothing waits for its old time. */
    suspend fun wake(job: AiJob, now: Long)
}
