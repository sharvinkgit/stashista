package com.stashista.core.domain

import com.stashista.core.domain.net.page
import com.stashista.core.model.AppSettings
import com.stashista.core.model.Failure
import com.stashista.core.model.ProcessingNotice
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.SaveSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PARITY A12 to A22, B08: the queue row first, then the page, then the link. */
class SavePipelineTest {
    private val env = SaveEnv()
    private val sites = env.sites

    @After
    fun close() = env.close()

    private fun share(url: String, title: String? = null, folder: String? = null) =
        SaveRequest(url, SaveSource.SHARE, title, folder)

    private suspend fun waiting() = env.pending.observeAll().first()

    @Test
    fun submitWritesTheQueueRowBeforeItReturnsAndStartsTheWorker() = runTest {
        assertEquals(SaveResult.Queued, env.pipeline.submit(share("Look: ${sites.httpUrl("/a")} nice")))
        assertEquals(listOf(sites.httpUrl("/a")), waiting().map { it.url })
        assertEquals(1, env.scheduler.starts)
        assertEquals(0, sites.http.requestCount) // nothing was read yet
    }

    @Test
    fun submitSurvivesKill() = runTest {
        env.pipeline.submit(share(sites.httpUrl("/a")))
        // "Killed": a new pipeline over the same stored rows finishes the work.
        sites.http.enqueue(page("<html><title>Alpha page</title></html>"))
        val second = DefaultSavePipeline(env.links, env.pending, Scraper(sites.client()), HostThrottle(0), env.settings, env.scheduler)
        assertEquals(1, second.runQueue()?.saved)
        assertEquals("Alpha page", env.repo.all.value.single().title)
        assertTrue(waiting().isEmpty())
    }

    @Test
    fun textWithoutALinkAndUnsafeAddressesAreNotLinks() = runTest {
        assertEquals(SaveResult.NotALink, env.pipeline.submit(share("hello there")))
        assertEquals(SaveResult.NotALink, env.pipeline.submit(share("ftp://example.com/file")))
        assertEquals(SaveResult.NotALink, env.pipeline.submit(share("https://user:pw@example.com/")))
        assertTrue(waiting().isEmpty())
        assertEquals(0, env.scheduler.starts)
    }

    @Test
    fun theSameLinkTwiceIsOneWaitingRow() = runTest {
        assertEquals(SaveResult.Queued, env.pipeline.submit(share(sites.httpUrl("/a?utm_source=x"))))
        assertEquals(SaveResult.AlreadyWaiting, env.pipeline.submit(share(sites.httpUrl("/a"))))
        assertEquals(1, waiting().size)
    }

    @Test
    fun aSavedLinkIsReportedWithItsTitleAndNeverQueuedAgain_b08() = runTest {
        sites.http.enqueue(page("<html><title>Alpha page</title></html>"))
        env.pipeline.submit(share(sites.httpUrl("/a")))
        env.pipeline.runQueue()
        val result = env.pipeline.submit(share(sites.httpUrl("/a")))
        assertEquals(SaveResult.AlreadySaved(env.repo.all.value.single().id, "Alpha page"), result)
        assertTrue(waiting().isEmpty())
    }

    @Test
    fun aDeletedLinkCanBeSavedAgain_b09() = runTest {
        sites.http.enqueue(page("<html><title>Alpha page</title></html>"))
        env.pipeline.submit(share(sites.httpUrl("/a")))
        env.pipeline.runQueue()
        env.pipeline.submit(share(sites.httpUrl("/a"))) // the key is now in the memory map
        env.repo.delete(listOf(env.repo.all.value.single().id))
        assertEquals(SaveResult.Queued, env.pipeline.submit(share(sites.httpUrl("/a"))))
    }

    @Test
    fun theUsersTitleIsKeptCutAndIgnoredWhenItLooksLikeAnAddress_a14() = runTest {
        sites.http.enqueue(page("<html><title>Page title</title></html>"))
        sites.http.enqueue(page("<html><title>Other title</title></html>"))
        env.pipeline.submit(share(sites.httpUrl("/a"), title = "  My   own title  "))
        env.pipeline.submit(share(sites.httpUrl("/b"), title = "https://example.com/x"))
        env.pipeline.runQueue()
        val titles = env.repo.all.value.associate { it.url.substringAfterLast('/') to it.title }
        assertEquals("My own title", titles["a"])
        assertEquals("Other title", titles["b"])
        assertEquals(200, LinkDetails.cleanUserTitle("x".repeat(500))?.length)
    }

    @Test
    fun aFolderChosenByTheUserIsKeptAndMarksTheLinkSorted() = runTest {
        sites.http.enqueue(page("<html><title>Alpha page</title></html>"))
        env.pipeline.submit(share(sites.httpUrl("/a"), folder = "Trips / Goa"))
        env.pipeline.runQueue()
        val link = env.repo.all.value.single()
        assertEquals("Trips/Goa", link.folderPath)
        assertTrue(link.userSorted)
    }

    @Test
    fun aFailedLinkStaysWithItsReasonAndDoesNotBlockTheNext_a16() = runTest {
        env.pipeline.submit(share("http://nowhere.example:${sites.http.port}/a")) // the name has no address: offline
        env.pipeline.submit(share(sites.httpUrl("/b")))
        sites.http.enqueue(page("<html><title>Beta</title></html>"))
        val run = assertNotNull(env.pipeline.runQueue())
        assertEquals(1, run.saved)
        assertEquals(1, run.failed)
        val left = waiting().single()
        assertEquals(Failure.OFFLINE, left.lastError)
        assertEquals(1, left.attempts)
        assertIs<ProcessingNotice.Done>(env.pipeline.state.value.notice)
    }

    @Test
    fun aPageThatCannotBeReadIsSavedWithoutDetails_a09() = runTest {
        env.pipeline.submit(share("http://10.0.0.5/admin")) // local address: saved, never fetched
        val run = assertNotNull(env.pipeline.runQueue())
        assertEquals(1, run.saved)
        assertEquals(0, sites.http.requestCount)
        assertEquals("10.0.0.5", env.repo.all.value.single().domain)
    }

    @Test
    fun aRateLimitedPageStaysWaiting() = runTest {
        env.pipeline.submit(share(sites.httpUrl("/a")))
        sites.http.enqueue(MockResponse.Builder().code(429).build())
        val run = assertNotNull(env.pipeline.runQueue())
        assertEquals(1, run.waiting)
        assertEquals(Failure.SITE_BLOCKED, waiting().single().lastError)
        assertTrue(env.repo.all.value.isEmpty())
    }

    @Test
    fun aSlowPageNeverOverwritesAnEditMadeMeanwhile_e10() = runTest {
        sites.http.enqueue(page("<html><title>Alpha page</title></html>"))
        env.pipeline.submit(share(sites.httpUrl("/a")))
        env.pipeline.runQueue()
        val id = env.repo.all.value.single().id
        env.repo.mutate(id) { it.copy(category = com.stashista.core.model.LinkCategory.PRODUCT, price = "10") } // carts hold products only
        // The same address is queued again by another route; while its page is read the user edits the link.
        env.pending.add(sites.httpUrl("/a"), null, null)
        sites.http.enqueue(page("<html><title>Alpha page v2</title><meta property='og:description' content='New words'></html>"))
        env.links.afterFind = {
            env.links.afterFind = {}
            env.repo.moveToFolder(listOf(id), "Mine")
            env.repo.setInCart(listOf(id), true)
        }
        val run = assertNotNull(env.pipeline.runQueue())
        assertEquals(1, run.alreadySaved)
        val link = env.repo.all.value.single()
        assertEquals("Mine", link.folderPath)
        assertTrue(link.inCart)
        assertEquals("New words", link.description) // where nobody edited, the new page applies
        assertEquals(ProcessingNotice.AlreadySaved::class, env.pipeline.state.value.notice!!::class)
    }

    @Test
    fun aLinkDeletedWhileItsPageWasReadIsSavedAgain_a22() = runTest {
        sites.http.enqueue(page("<html><title>Alpha page</title></html>"))
        env.pipeline.submit(share(sites.httpUrl("/a")))
        env.pipeline.runQueue()
        env.pending.add(sites.httpUrl("/a"), null, null)
        sites.http.enqueue(page("<html><title>Alpha page</title></html>"))
        env.links.afterFind = {
            env.links.afterFind = {}
            env.repo.delete(listOf(it!!.id))
        }
        env.pipeline.runQueue()
        assertEquals(1, env.repo.all.value.size)
        assertTrue(waiting().isEmpty())
    }

    @Test
    fun syncTapsWithin800msAreIgnoredAndARunningQueueRefusesAnother_a19() = runTest {
        assertTrue(env.pipeline.processNow())
        env.monotonic.set(799)
        assertFalse(env.pipeline.processNow())
        env.monotonic.set(1_700)
        assertTrue(env.pipeline.processNow())
        assertEquals(2, env.scheduler.starts)
    }

    @Test
    fun anEmptySyncSaysSoOnlyWhenTheUserAskedForIt_a20() = runTest {
        env.pipeline.runQueue()
        assertNull(env.pipeline.state.value.notice)
        env.pipeline.processNow()
        env.pipeline.runQueue()
        assertEquals(0, (env.pipeline.state.value.notice as ProcessingNotice.Done).saved)
    }

    @Test
    fun aLinkIsQueuedForAiOnlyWhenAiIsOnAndTheUserDidNotChooseAFolder() = runTest {
        val ai = SaveEnv(settings = AppSettings(aiOn = true, aiAutoSort = true), ai = true)
        try {
            ai.sites.http.enqueue(page("<html><title>Alpha page</title></html>"))
            ai.sites.http.enqueue(page("<html><title>Beta page</title></html>"))
            ai.pipeline.submit(share(ai.sites.httpUrl("/a")))
            ai.pipeline.submit(share(ai.sites.httpUrl("/b"), folder = "Mine"))
            ai.pipeline.runQueue()
            val queued = ai.aiStore.nextBatch(com.stashista.core.model.AiJob.SORT, 20, Long.MAX_VALUE).map { it.item.title }
            assertEquals(listOf("Alpha page"), queued)
        } finally {
            ai.close()
        }
        // Off means off.
        sites.http.enqueue(page("<html><title>Gamma</title></html>"))
        env.pipeline.submit(share(sites.httpUrl("/c")))
        env.pipeline.runQueue()
        assertTrue(env.aiStore.nextBatch(com.stashista.core.model.AiJob.SORT, 20, Long.MAX_VALUE).isEmpty())
    }
}
