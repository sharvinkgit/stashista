package com.stashista.core.domain

import com.stashista.core.model.AiJob
import com.stashista.core.model.AiJobs
import com.stashista.core.model.AiStop
import com.stashista.core.model.AiStore
import com.stashista.core.model.FolderRepository
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.QueuedAi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId

/**
 * Drains the SORT queue that the save pipeline fills (PLAN 4.5, PARITY J01, J05). Batches of 20 go to [AiJobs.run]; answers
 * are applied additively and the row is finished. A missing answer with no stop counts as an attempt and the link leaves
 * the queue after [MAX_ATTEMPTS] (it keeps its rule-based folders). A stop (resting key, no key, daily limit, switched off,
 * offline, provider trouble) never counts: the rows wait with `retryAfter` and the run ends.
 * With AI not ready nothing is sent and the queue is left as it is.
 */
class AiQueueWorker(
    private val store: AiStore,
    private val ai: AiJobs,
    private val links: LinkRepository,
    private val folders: FolderRepository,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val applier = AnswerApplier(links, FolderTagger(links, folders), now)

    /** Runs until no row is due. Returns the wait in milliseconds before more is due, or null when nothing waits. */
    suspend fun drain(): Long? {
        if (!ai.ready.first()) return null
        while (true) {
            val batch = store.nextBatch(AiJob.SORT, BATCH_SIZE, now())
            if (batch.isEmpty()) break
            if (!runBatch(batch)) break
        }
        return store.nextDue()?.let { (it - now()).coerceAtLeast(MIN_WAIT) }
    }

    /** False when the run must end. */
    private suspend fun runBatch(batch: List<QueuedAi>): Boolean {
        val rows = batch.mapNotNull { q -> links.get(q.item.linkId)?.takeIf { !it.userSorted && it.aiSortedAt == null }?.let { q to it } }
        val skipped = batch.map { it.item.linkId } - rows.map { it.first.item.linkId }.toSet()
        if (skipped.isNotEmpty()) store.finish(skipped, AiJob.SORT) // deleted, sorted by the user or by AI meanwhile
        if (rows.isEmpty()) return true
        val items = rows.map { (q, link) -> q.item.copy(folders = listOf(link.folderPath) + link.tags.map { it.folderPath }) }
        val result = try {
            ai.run(AiJob.SORT, items, folders.paths())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return false // the rows stay as they are; the next run tries again
        }
        val known = folders.paths().toCollection(LinkedHashSet())
        val done = mutableListOf<Long>()
        for ((q, link) in rows) {
            val answer = result.answers[q.item.linkId] ?: continue
            try {
                applier.apply(link, answer, known, fresh = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // One bad link never stops the run; it is finished like the rest so it cannot block the queue.
            }
            done += q.item.linkId
        }
        if (done.isNotEmpty()) store.finish(done, AiJob.SORT)
        val open = rows.filter { it.first.item.linkId !in done }
        if (open.isEmpty()) return true
        val stop = result.stop
        if (stop == null) {
            val (last, again) = open.partition { it.first.attempts + 1 >= MAX_ATTEMPTS }
            if (last.isNotEmpty()) store.finish(last.map { it.first.item.linkId }, AiJob.SORT)
            if (again.isNotEmpty()) store.retryAfter(again.map { it.first.item.linkId }, AiJob.SORT, now() + ANSWER_RETRY, true)
            return true
        }
        store.retryAfter(open.map { it.first.item.linkId }, AiJob.SORT, waitFor(stop), false)
        return false
    }

    private fun waitFor(stop: AiStop): Long = when (stop) {
        is AiStop.Resting -> stop.until
        AiStop.DailyLimit -> Instant.ofEpochMilli(now()).atZone(zone()).toLocalDate().plusDays(1).atStartOfDay(zone()).toInstant().toEpochMilli()
        AiStop.Offline, AiStop.ProviderProblem -> now() + SHORT_WAIT
        AiStop.NoKey, AiStop.SwitchedOff -> now() + LONG_WAIT // the user must act; turning AI on starts the worker again
    }

    companion object {
        const val BATCH_SIZE = 20
        const val MAX_ATTEMPTS = 3
        private const val ANSWER_RETRY = 5 * 60_000L
        private const val SHORT_WAIT = 10 * 60_000L
        private const val LONG_WAIT = 6 * 60 * 60_000L
        private const val MIN_WAIT = 60_000L
    }
}
