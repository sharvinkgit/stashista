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
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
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
    fun twoDrainsAtOnceMakeOneRun() = runTest {
        queue(3).forEach { ai.answers[it] = AiAnswer() }
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val slow = object : com.stashista.core.model.AiJobs by ai {
            override suspend fun run(job: AiJob, items: List<AiItem>, knownFolders: List<String>, fresh: Boolean): com.stashista.core.model.AiBatch {
                gate.await()
                return ai.run(job, items, knownFolders, fresh)
            }
        }
        val w = AiQueueWorker(store, slow, env.links, env.folders, env.now)
        val a = async { w.drain() }
        val b = async { w.drain() }
        yield()
        gate.complete(Unit)
        a.await(); b.await()
        assertEquals(1, ai.runs.size)
    }

    @Test
    fun aStopEndsTheRunAndTheWaitIsThatOfTheStop() = runTest {
        queue(45)
        ai.stop = AiStop.Offline
        val wait = worker.drain()!!
        assertEquals(1, ai.runs.size)
        assertTrue(wait in 599_000L..600_000L, "wait $wait")
    }

    @Test
    fun aCallThatThrowsCountsAnAttemptAndDoesNotBlockTheQueue() = runTest {
        queue(1)
        val boom = object : com.stashista.core.model.AiJobs by ai {
            override suspend fun run(job: AiJob, items: List<AiItem>, knownFolders: List<String>, fresh: Boolean): com.stashista.core.model.AiBatch =
                error("provider crashed")
        }
        val w = AiQueueWorker(store, boom, env.links, env.folders, env.now)
        assertTrue(w.drain()!! >= 60_000)
        assertEquals(1, store.nextBatch(AiJob.SORT, 10, Long.MAX_VALUE).single().attempts)
    }

    @Test
    fun aCutShortAnswerSendsTheSkippedLinksOnceMoreInTheSameRun() = runTest {
        val ids = queue(20)
        ids.take(15).forEach { ai.answers[it] = AiAnswer() }
        worker.drain()
        assertEquals(listOf(20, 5), ai.runs.map { it.second.size })
        assertEquals(5, waiting().size)
        assertTrue(waiting().all { it.attempts == 1 })
    }

    @Test
    fun aBadGroupOfFiveCostsTheOtherWaitingLinksNothing() = runTest {
        val ids = queue(20)
        val bad = ids.take(5).toSet()
        val sent = mutableListOf<Set<Long>>()
        val fives = object : com.stashista.core.model.AiJobs by ai { // like the built-in keys: five links a request
            override suspend fun run(job: AiJob, items: List<AiItem>, knownFolders: List<String>, fresh: Boolean): com.stashista.core.model.AiBatch {
                val part = items.take(5).map { it.linkId }.toSet().also { sent += it }
                val answers = (part - bad).associateWith { AiAnswer() }
                return com.stashista.core.model.AiBatch(answers, notSent = items.map { it.linkId }.toSet() - part)
            }
        }
        AiQueueWorker(store, fives, env.links, env.folders, env.now).drain()
        assertEquals(ids.chunked(5).map { it.toSet() }, sent.distinct())
        assertEquals(bad, waiting().map { it.item.linkId }.toSet())
        assertTrue(waiting().all { it.attempts == 1 })
    }

    @Test
    fun theRequestAsksForNoShopRangeOrCreatorYet() = runTest {
        queue(1)
        worker.drain()
        assertTrue(ai.runs.single().second.none { it.wantsShopRange || it.wantsCreator })
    }

    @Test
    fun aFailingAiStepStillPlansTheRetryOfTheSaveRows() = runTest {
        val e = SaveEnv(settings = AppSettings(aiOn = true), ai = true)
        try {
            val boom = object : com.stashista.core.model.AiJobs by ai {
                override val ready = kotlinx.coroutines.flow.flowOf(true)
                override suspend fun run(job: AiJob, items: List<AiItem>, knownFolders: List<String>, fresh: Boolean): com.stashista.core.model.AiBatch =
                    throw java.io.IOException("x")
            }
            val bad = AiQueueWorker(object : com.stashista.core.model.AiStore by e.aiStore {
                override suspend fun nextBatch(job: AiJob, limit: Int, now: Long): List<com.stashista.core.model.QueuedAi> = error("db")
            }, boom, e.repo, com.stashista.core.model.fake.FakeFolderRepository(e.repo, e.now), e.now)
            PendingWorker(e.pipeline, e.scheduler, bad).run()
            assertEquals(1, e.scheduler.retries.size)
        } finally {
            e.close()
        }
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

    @Test
    fun theQueuedItemRemembersWhetherTheTitleCameFromTheUser() = runTest {
        val e = SaveEnv(settings = AppSettings(aiOn = true), ai = true)
        try {
            for ((path, title) in listOf("/mine" to "My own title", "/none" to null)) {
                e.sites.http.enqueue(com.stashista.core.domain.net.page("<html><title>Page</title></html>"))
                e.pipeline.submit(com.stashista.core.model.SaveRequest(e.sites.httpUrl(path), com.stashista.core.model.SaveSource.SHARE, title))
            }
            e.pipeline.runQueue()
            val items = e.aiStore.nextBatch(AiJob.SORT, 10, Long.MAX_VALUE).map { it.item }.associateBy { it.url.substringAfterLast('/') }
            assertTrue(items.getValue("mine").userTitle)
            assertTrue(!items.getValue("none").userTitle)
        } finally {
            e.close()
        }
    }
}
