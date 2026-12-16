package com.stashista.core.domain

import com.stashista.core.domain.net.page
import com.stashista.core.model.Failure
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PARITY A17, FIX-20: the background job and its retry schedule. */
class PendingWorkerTest {
    private val env = SaveEnv()
    private val sites = env.sites

    @After
    fun close() = env.close()

    private suspend fun queue(path: String) = env.pipeline.submit(SaveRequest(sites.httpUrl(path), SaveSource.SHARE))

    @Test
    fun theScheduleIsOneMinuteTenMinutesOneHourThenEverySixHours() {
        val min = 60_000L
        assertEquals(listOf(min, 10 * min, 60 * min, 360 * min, 360 * min), listOf(1, 2, 3, 4, 50).map(SaveRetry::delayAfter))
        assertEquals(min, SaveRetry.delayAfter(0))
    }

    @Test
    fun aRunSavesWhatItCanAndPlansARetryForTheRest() = runTest {
        env.pipeline.submit(SaveRequest("http://nowhere.example:${sites.http.port}/a", SaveSource.SHARE))
        queue("/b")
        sites.http.enqueue(page("<html><title>Beta</title></html>"))
        env.worker.run()
        assertEquals(1, env.repo.all.value.size)
        assertEquals(listOf(60_000L), env.scheduler.retries) // the failed row has one attempt
        val left = env.pending.observeAll().first().single()
        assertEquals(Failure.OFFLINE, left.lastError)
    }

    @Test
    fun theWaitGrowsWithEachFailedRun() = runTest {
        env.pipeline.submit(SaveRequest("http://nowhere.example:${sites.http.port}/a", SaveSource.SHARE))
        repeat(5) { env.worker.run() }
        assertEquals(listOf(1L, 10, 60, 360, 360).map { it * 60_000 }, env.scheduler.retries)
        assertEquals(1, env.pending.observeAll().first().size) // a failed row is never deleted by itself
    }

    @Test
    fun anEmptyQueueCancelsTheRetry() = runTest {
        queue("/a")
        sites.http.enqueue(page("<html><title>Alpha</title></html>"))
        env.worker.run()
        assertTrue(env.scheduler.retries.isEmpty())
        assertEquals(1, env.scheduler.cancelled)
    }

    @Test
    fun aRunThatIsAlreadyGoingLeavesTheScheduleAlone() = runTest {
        // A second call while the first holds the queue does nothing (the first run picks up new rows by itself).
        var inner: QueueRun? = QueueRun(0, 0, 0, 0, 0)
        env.links.afterFind = {}
        queue("/a")
        sites.http.enqueue(page("<html><title>Alpha</title></html>"))
        env.links.afterFind = { inner = env.pipeline.runQueue() }
        env.pipeline.runQueue()
        assertNull(inner)
    }
}
