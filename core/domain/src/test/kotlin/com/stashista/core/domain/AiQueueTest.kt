package com.stashista.core.domain

import com.stashista.core.model.AiAnswer
import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiStop
import com.stashista.core.model.AppSettings
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.TagSource
import com.stashista.core.model.fake.FakeAiJobs
import com.stashista.core.model.fake.FakeAiStore
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PARITY J01, J05, J09 and PLAN 4.5: what the queue sends, applies, counts and waits for. */
class AiQueueTest {
    private val env = SortEnv()
    private val store = FakeAiStore(env.now)
    private val ai = FakeAiJobs().also { it.ready.value = true }
    private val worker = AiQueueWorker(store, ai, env.links, env.folders, env.now)

    private suspend fun queue(n: Int, start: Int = 0): List<Long> = (start until start + n).map { i ->
        val id = env.add("https://s$i.example/p")
        val link = env.row(id)
        store.enqueue(AiItem(id, link.canonicalKey, link.url, link.title, "", "page text", LinkCategory.WEBSITE, listOf(link.folderPath)), AiJob.SORT)
        id
    }

    private suspend fun waiting() = store.nextBatch(AiJob.SORT, 100, Long.MAX_VALUE)

    @Test
    fun twentyNewLinksAreOneCallAndTheirAnswersOnlyAddFolders() = runTest {
        val ids = queue(20)
        ids.forEach { ai.answers[it] = AiAnswer(folders = listOf("Websites/Recipes")) }
        assertNull(worker.drain())
        assertEquals(1, ai.runs.size)
        assertEquals(20, ai.runs.single().second.size)
        assertTrue(waiting().isEmpty())
        ids.forEach {
            val l = env.row(it)
            assertEquals("Websites", l.folderPath)
            assertEquals(listOf("Websites/Recipes"), env.tags(l))
            assertTrue(l.tags.all { t -> t.source == TagSource.AI })
        }
    }

    @Test
    fun moreThanTwentyGoInBatchesOfTwenty() = runTest {
        queue(45).forEach { ai.answers[it] = AiAnswer() }
        worker.drain()
        assertEquals(listOf(20, 20, 5), ai.runs.map { it.second.size })
    }

    @Test
    fun aNullStopCountsAnAttemptAndTheThirdLeavesTheQueue() = runTest {
        val id = queue(1).single()
        repeat(2) {
            assertTrue(worker.drain()!! >= 60_000)
            assertEquals(it + 1, waiting().single().attempts)
            env.time += 10 * 60_000 // the retry time passes
        }
        assertTrue(waiting().single().attempts == 2)
        worker.drain()
        assertTrue(waiting().isEmpty())
        assertEquals(3, ai.runs.size)
        assertEquals("Websites", env.row(id).folderPath) // keeps its rule-based folder
    }

    @Test
    fun stopsNeverCountAsAnAttempt() = runTest {
        queue(2)
        val stops = listOf<() -> AiStop>({ AiStop.Resting(env.time + 60_000) }, { AiStop.NoKey }, { AiStop.DailyLimit }, { AiStop.SwitchedOff }, { AiStop.Offline }, { AiStop.ProviderProblem })
        for (make in stops) {
            env.time += 7 * 24 * 3_600_000L // everything is due again
            val stop = make()
            ai.stop = stop
            val wait = worker.drain()
            assertTrue(wait != null, "$stop")
            assertTrue(store.nextBatch(AiJob.SORT, 100, env.time).isEmpty(), "$stop") // not due: the rows wait
            val rows = store.nextBatch(AiJob.SORT, 100, Long.MAX_VALUE)
            assertTrue(rows.all { it.attempts == 0 }, "$stop")
        }
    }

    @Test
    fun aRestWaitsUntilItEnds() = runTest {
        queue(1)
        val until = env.time + 5 * 60_000
        ai.stop = AiStop.Resting(until)
        val wait = worker.drain()
        assertEquals(until - env.time, wait)
        assertEquals(1, ai.runs.size)
        assertEquals(1, ai.runs.size.also { worker.drain() }) // not due: no second call
    }

    @Test
    fun answeredLinksAreFinishedAndTheRestKeepWaitingWhenAStopComes() = runTest {
        val ids = queue(3)
        ai.answers[ids[0]] = AiAnswer(folders = listOf("Websites/Tech"))
        ai.stop = AiStop.Resting(env.time + 60_000)
        worker.drain()
        assertEquals(listOf("Websites/Tech"), env.tags(env.row(ids[0])))
        assertEquals(2, store.nextBatch(AiJob.SORT, 10, Long.MAX_VALUE).size)
    }

    @Test
    fun notReadyMeansNothingIsSentAndNothingChanges() = runTest {
        queue(3)
        ai.ready.value = false
        assertNull(worker.drain())
        assertTrue(ai.runs.isEmpty())
        assertEquals(3, waiting().size)
    }

    @Test
    fun deletedAndUserSortedLinksAreDroppedWithoutACall() = runTest {
        val (a, b) = queue(2)
        env.links.delete(listOf(a))
        env.links.mutate(b) { it.copy(userSorted = true) }
        worker.drain()
        assertTrue(ai.runs.isEmpty())
        assertTrue(waiting().isEmpty())
    }

    @Test
    fun theWorkerRunsAfterTheSaveQueueAndPlansItsOwnRetry() = runTest {
        val e = SaveEnv(settings = AppSettings(aiOn = true), ai = true)
        try {
            val fake = FakeAiJobs().also { it.ready.value = true; it.stop = AiStop.Offline }
            val w = PendingWorker(e.pipeline, e.scheduler, AiQueueWorker(e.aiStore, fake, e.repo, com.stashista.core.model.fake.FakeFolderRepository(e.repo, e.now), e.now))
            e.sites.http.enqueue(com.stashista.core.domain.net.page("<html><title>Alpha</title></html>"))
            e.pipeline.submit(com.stashista.core.model.SaveRequest(e.sites.httpUrl("/a"), com.stashista.core.model.SaveSource.SHARE))
            w.run()
            assertEquals(1, fake.runs.size)
            assertEquals(1, e.scheduler.retries.size) // the offline rest, not a cancel
        } finally {
            e.close()
        }
    }
}
