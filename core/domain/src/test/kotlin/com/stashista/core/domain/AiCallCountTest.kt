package com.stashista.core.domain

import com.stashista.core.domain.net.page
import com.stashista.core.model.AiAnswer
import com.stashista.core.model.AppSettings
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.fake.FakeAiJobs
import com.stashista.core.model.fake.FakeFolderRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PARITY J01, J05, J09 (FIX-04, FIX-06): AI is called in batches, and never for what is already saved or when it is off. */
class AiCallCountTest {
    private fun fakeAi() = FakeAiJobs().also { it.ready.value = true }

    private suspend fun save20(e: SaveEnv, from: Int = 0): List<SaveResult> = (from until from + 20).map { i ->
        e.sites.http.enqueue(page("<html><title>Page $i</title></html>"))
        e.pipeline.submit(SaveRequest(e.sites.httpUrl("/p$i"), com.stashista.core.model.SaveSource.SHARE))
    }

    private fun worker(e: SaveEnv, ai: FakeAiJobs) =
        PendingWorker(e.pipeline, e.scheduler, AiQueueWorker(e.aiStore, ai, e.repo, FakeFolderRepository(e.repo, e.now), e.now))

    @Test
    fun twentyNewLinksNeedAtMostTwoCallsAndTheSameTwentyAgainNone() = runTest {
        val e = SaveEnv(settings = AppSettings(aiOn = true), ai = true)
        try {
            val ai = fakeAi()
            val w = worker(e, ai)
            assertTrue(save20(e).all { it == SaveResult.Queued })
            e.pipeline.runQueue() // saves and queues the 20
            e.repo.unsortedIds(null).forEach { ai.answers[it] = AiAnswer() }
            w.run()
            assertEquals(20, e.repo.observeAll().first().size)
            assertTrue(e.aiStore.nextBatch(com.stashista.core.model.AiJob.SORT, 100, Long.MAX_VALUE).isEmpty(), "queue empty after round 1")
            assertTrue(ai.runs.size <= 2, "calls: ${ai.runs.size}")
            ai.runs.clear()
            val again = save20(e)
            assertTrue(again.all { it is SaveResult.AlreadySaved }, again.toString())
            w.run()
            assertEquals(0, ai.runs.size)
        } finally {
            e.close()
        }
    }

    @Test
    fun aiOffSendsNothingAndQueuesNothing() = runTest {
        val e = SaveEnv(settings = AppSettings(aiOn = false), ai = false)
        try {
            val ai = fakeAi() // even a ready AI is not asked: nothing is queued
            val w = worker(e, ai)
            save20(e)
            w.run()
            assertTrue(ai.runs.isEmpty())
            assertTrue(e.aiStore.nextBatch(com.stashista.core.model.AiJob.SORT, 100, Long.MAX_VALUE).isEmpty())
        } finally {
            e.close()
        }
    }

    @Test
    fun reelsAreQueuedOnlyWithTheReelSwitch() = runTest {
        for ((reels, expected) in listOf(true to 1, false to 0)) {
            val e = SaveEnv(settings = AppSettings(aiOn = true, aiAutoSort = false, aiSortReels = reels), ai = true, extraHosts = listOf("www.instagram.com"))
            try {
                e.sites.http.enqueue(page("<html><title>r</title></html>"))
                e.pipeline.submit(SaveRequest(e.sites.httpUrl("/reel/Cabc123/", "www.instagram.com"), com.stashista.core.model.SaveSource.SHARE))
                e.pipeline.runQueue()
                assertEquals(expected, e.aiStore.nextBatch(com.stashista.core.model.AiJob.SORT, 100, Long.MAX_VALUE).size, "reels=$reels")
            } finally {
                e.close()
            }
        }
    }
}
