package com.stashista.core.domain

import com.stashista.core.model.AiJob
import com.stashista.core.model.AiBatch
import com.stashista.core.model.AiItem
import com.stashista.core.model.CreatorRepository
import com.stashista.core.model.SitePriceRepository
import com.stashista.core.model.AiJobs
import com.stashista.core.model.LinkItem
import com.stashista.core.model.AiStop
import com.stashista.core.model.AiStore
import com.stashista.core.model.FolderRepository
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.QueuedAi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId

/**
 * Drains the SORT queue that the save pipeline fills (PLAN 4.5, PARITY J01, J05). Batches of 20 go to [AiJobs.run]; answers
 * are applied additively and the row is finished. A missing answer with no stop counts as an attempt and the link leaves
 * the queue after [MAX_ATTEMPTS] (it keeps its rule-based folders); links that were not in the request stay due and lose nothing. A stop (resting key, no key, daily limit, switched off,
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
    sitePrices: SitePriceRepository? = null,
    creators: CreatorRepository? = null,
) {
    private val extras = AiExtras(links, sitePrices, creators, now, zone)
    private val applier = AnswerApplier(links, FolderTagger(links, folders), now, extras)
    private val lock = Mutex()

    /**
     * Runs until no row is due. Returns the wait in milliseconds before more is due, or null when nothing waits.
     * Runs one at a time (the app must create a single [AiQueueWorker]; two work names may call this together).
     */
    suspend fun drain(): Long? = lock.withLock {
        if (!ai.ready.first()) return null
        while (true) {
            val batch = store.nextBatch(AiJob.SORT, BATCH_SIZE, now())
            if (batch.isEmpty()) break
            // A stop ends the run: wait for that stop, not for an older row that is due (it would wake us every minute).
            runBatch(batch)?.let { until -> return (until - now()).coerceAtLeast(MIN_WAIT) }
        }
        store.nextDue()?.let { (it - now()).coerceAtLeast(MIN_WAIT) }
    }

    /** Null to go on; otherwise the time the run ends for. */
    private suspend fun runBatch(batch: List<QueuedAi>): Long? {
        val rows = batch.mapNotNull { q -> links.get(q.item.linkId)?.takeIf { it.mayBeRead() && !it.userSorted && it.aiSortedAt == null }?.let { q to it } }
        val skipped = batch.map { it.item.linkId } - rows.map { it.first.item.linkId }.toSet()
        if (skipped.isNotEmpty()) store.finish(skipped, AiJob.SORT) // deleted, not a web page, or sorted by the user or by AI meanwhile
        if (rows.isEmpty()) return null
        val known = folders.paths().toCollection(LinkedHashSet())
        // Set once per batch: the second try below asks the same questions.
        val items = rows.map { (q, link) ->
            val item = q.item.copy(folders = listOf(link.folderPath) + link.tags.map { it.folderPath })
            extras.ask(item, link, q.item.wantsShopRange, q.item.wantsCreator) to link
        }
        val asked = items.associate { it.first.linkId to it.first }
        val first = ask(items.map { it.first }) ?: run {
            extras.sent(items, asked.keys)
            return failedCall(rows)
        }
        var open = applyAnswers(rows, first, known, asked)
        var stop = first.stop
        if (stop == null && open.isNotEmpty() && open.size < rows.size && first.notSent.isEmpty()) {
            // Cut short: the skipped links go once more in this run, one extra request at most (PLAN 4.5).
            val second = ask(open.map { asked.getValue(it.first.item.linkId) }) ?: return failedCall(open)
            open = applyAnswers(open, second, known, asked)
            stop = second.stop
        }
        extras.sent(items, first.notSent + if (stop != null) open.map { it.first.item.linkId } else emptyList())
        if (open.isEmpty()) return null
        if (stop == null) {
            // Links that were not sent stay due. Should nothing at all have moved, they count too, so the run always ends.
            val tried = open.filter { it.first.item.linkId !in first.notSent }.ifEmpty { if (open.size == rows.size) open else emptyList() }
            val (last, again) = tried.partition { it.first.attempts + 1 >= MAX_ATTEMPTS }
            if (last.isNotEmpty()) store.finish(last.map { it.first.item.linkId }, AiJob.SORT)
            if (again.isNotEmpty()) store.retryAfter(again.map { it.first.item.linkId }, AiJob.SORT, now() + ANSWER_RETRY, true)
            return null
        }
        val until = waitFor(stop)
        store.retryAfter(open.map { it.first.item.linkId }, AiJob.SORT, until, false)
        return until
    }

    private suspend fun ask(items: List<AiItem>): AiBatch? {
        return try {
            ai.run(AiJob.SORT, items, folders.paths())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** A call that threw counts as an attempt, so one poison batch cannot block the queue for ever. */
    private suspend fun failedCall(rows: List<Pair<QueuedAi, LinkItem>>): Long {
        val (last, again) = rows.partition { it.first.attempts + 1 >= MAX_ATTEMPTS }
        if (last.isNotEmpty()) store.finish(last.map { it.first.item.linkId }, AiJob.SORT)
        val until = now() + ANSWER_RETRY
        if (again.isNotEmpty()) store.retryAfter(again.map { it.first.item.linkId }, AiJob.SORT, until, true)
        return until
    }

    /** Applies and finishes the answered rows; returns the rows without an answer. */
    private suspend fun applyAnswers(
        rows: List<Pair<QueuedAi, LinkItem>>, result: AiBatch, known: MutableSet<String>, asked: Map<Long, AiItem>,
    ): List<Pair<QueuedAi, LinkItem>> {
        val done = mutableListOf<Long>()
        for ((q, link) in rows) {
            val answer = result.answers[q.item.linkId] ?: continue
            try {
                applier.applyQueued(link, answer, known, asked.getValue(q.item.linkId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // One bad link never stops the run; it is finished like the rest so it cannot block the queue.
            }
            done += q.item.linkId
        }
        if (done.isNotEmpty()) store.finish(done, AiJob.SORT)
        return rows.filter { it.first.item.linkId !in done }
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
