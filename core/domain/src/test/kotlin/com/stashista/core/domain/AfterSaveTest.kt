package com.stashista.core.domain

import com.stashista.core.domain.net.page
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveSource
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PARITY I02: a new link is handed to the creator step; a failing step never loses the link. */
class AfterSaveTest {
    private val env = SaveEnv()

    @After
    fun close() = env.close()

    private fun pipeline(afterSave: suspend (Long, ScrapeResult?) -> Unit) = DefaultSavePipeline(
        env.links, env.pending, Scraper(env.sites.client()), HostThrottle(0), env.settings, env.scheduler, afterSave = afterSave,
    )

    @Test
    fun theStepGetsTheIdOfTheSavedLink() = runTest {
        env.sites.http.enqueue(page("<html><title>Alpha page</title></html>"))
        val seen = mutableListOf<Long>()
        val p = pipeline { id, _ -> seen += id }
        p.submit(SaveRequest(env.sites.httpUrl("/a"), SaveSource.SHARE))
        assertEquals(1, p.runQueue()?.saved)
        assertEquals(listOf(env.repo.all.value.single().id), seen)
    }

    @Test
    fun aStepThatThrowsDoesNotUndoTheSave() = runTest {
        env.sites.http.enqueue(page("<html><title>Alpha page</title></html>"))
        val p = pipeline { _, _ -> error("boom") }
        p.submit(SaveRequest(env.sites.httpUrl("/a"), SaveSource.SHARE))
        assertEquals(1, p.runQueue()?.saved)
        assertTrue(env.repo.all.value.size == 1)
    }
}
