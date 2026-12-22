package com.stashista.core.domain

import com.stashista.core.domain.net.page
import com.stashista.core.model.SaveExtras
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.SaveSource
import com.stashista.core.model.TagSource
import com.stashista.core.model.fake.fakeLink
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Undo right after saving removes only what that save made, and leaves nothing in Recently removed. */
class UndoTest {
    @Test
    fun undoRemovesTheWaitingRowOrTheNewLinkOnly() = runTest {
        val env = SaveEnv()
        val url = env.sites.httpUrl("/a")
        env.pipeline.submit(SaveRequest(url, SaveSource.SHARE))
        assertTrue(env.pipeline.cancel(url, since = 0))
        assertEquals(0, env.pending.observeAll().first().size)

        env.sites.http.enqueue(page())
        val since = env.clock.get()
        env.pipeline.submit(SaveRequest(url, SaveSource.SHARE))
        env.pipeline.runQueue()
        assertTrue(env.pipeline.cancel(url, since))
        assertEquals(emptyList(), env.repo.all.value)
        assertEquals(emptyList(), env.repo.observeRemoved().first())
        env.close()
    }

    @Test
    fun aLinkThatWasThereBeforeStays() = runTest {
        val env = SaveEnv()
        val url = env.sites.httpUrl("/old")
        env.repo.save(fakeLink(url, createdAt = 10))
        val since = env.clock.get()

        val again = env.pipeline.submit(SaveRequest(url, SaveSource.SHARE))
        val fresh = env.pipeline.submit(SaveRequest(env.sites.httpUrl("/new"), SaveSource.SHARE))

        assertTrue(again is SaveResult.AlreadySaved)
        assertEquals(SaveResult.Queued, fresh)
        assertFalse(env.pipeline.cancel(url, since))
        assertEquals(1, env.repo.all.value.size)
        env.close()
    }

    @Test
    fun aTagPickedAfterTheSaveStaysTheUsers() = runTest {
        val env = SaveEnv()
        val url = env.sites.httpUrl("/b")
        env.sites.http.enqueue(page("<html><title>Pasta recipe</title></html>"))
        val since = env.clock.get()
        env.pipeline.submit(SaveRequest(url, SaveSource.SHARE))
        env.pipeline.runQueue()

        assertTrue(env.pipeline.addExtras(url, since, SaveExtras(tags = listOf("Dinner"))))

        val link = env.repo.all.value.single()
        assertEquals(TagSource.USER, link.tags.single().source)
        assertTrue(link.tags.single().folderPath.endsWith("/Dinner"))
        assertFalse(link.userSorted)
        env.close()
    }
}
