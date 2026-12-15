package com.stashista.core.domain

import com.stashista.core.domain.net.page
import com.stashista.core.domain.net.redirect
import com.stashista.core.model.ProcessingNotice
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveSource
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** PARITY A21: short links and `/share/` links are resolved first and keyed by where they lead. */
class ShareLinkResolveTest {
    private val env = SaveEnv(extraHosts = listOf("bit.ly", "www.instagram.com"))
    private val sites = env.sites

    @After
    fun close() = env.close()

    @Test
    fun knownShortenersAndShareLinksNeedResolving() {
        assertTrue(ShareLinks.needsResolving("https://bit.ly/abc"))
        assertTrue(ShareLinks.needsResolving("https://amzn.in/d/xyz"))
        assertTrue(ShareLinks.needsResolving("https://www.instagram.com/share/reel/AbC/"))
        assertTrue(ShareLinks.needsResolving("https://www.facebook.com/share/p/AbC/"))
        assertEquals(false, ShareLinks.needsResolving("https://example.com/share/x"))
        assertEquals(false, ShareLinks.needsResolving("https://www.instagram.com/reel/AbC/"))
    }

    @Test
    fun theDestinationReplacesTheShortLink() {
        assertEquals("https://example.com/item/1", ShareLinks.storedUrl("https://bit.ly/abc", "https://example.com/item/1"))
        assertEquals("https://bit.ly/abc", ShareLinks.storedUrl("https://bit.ly/abc", null))
        assertEquals("https://example.com/a", ShareLinks.storedUrl("https://example.com/a", "https://example.com/b")) // not a short link
    }

    @Test
    fun loginWallsAndOtherShortLinksAreNeverStored() {
        assertEquals(
            "https://www.instagram.com/share/p/X/",
            ShareLinks.storedUrl("https://www.instagram.com/share/p/X/", "https://www.instagram.com/accounts/login/?next=/p/X/"),
        )
        assertEquals("https://bit.ly/abc", ShareLinks.storedUrl("https://bit.ly/abc", "https://tinyurl.com/zzz"))
        assertEquals("https://bit.ly/abc", ShareLinks.storedUrl("https://bit.ly/abc", "not a link"))
    }

    @Test
    fun aShortLinkIsSavedUnderItsDestination() = runTest {
        val target = sites.httpUrl("/final")
        sites.http.enqueue(redirect(target))
        sites.http.enqueue(page("<html><title>Final page</title></html>"))
        env.pipeline.submit(SaveRequest("http://bit.ly:${sites.http.port}/abc", SaveSource.SHARE))
        env.pipeline.runQueue()
        val link = env.repo.all.value.single()
        assertEquals(target, link.url)
        assertEquals(com.stashista.core.model.CanonicalKeys.keyOf(target), link.canonicalKey)
    }

    @Test
    fun aShareLinkThatLeadsToASavedPostIsReportedAsAlreadySaved_b08() = runTest {
        sites.http.enqueue(page("<html><title>Reel one</title></html>"))
        env.pipeline.submit(SaveRequest("http://www.instagram.com:${sites.http.port}/reel/ABC123/", SaveSource.SHARE))
        env.pipeline.runQueue()
        sites.http.enqueue(redirect("http://www.instagram.com:${sites.http.port}/reel/ABC123/?igsh=zzz"))
        sites.http.enqueue(page("<html><title>Reel one</title></html>"))
        env.pipeline.submit(SaveRequest("http://www.instagram.com:${sites.http.port}/share/reel/TOKEN/", SaveSource.SHARE))
        val run = env.pipeline.runQueue()
        assertEquals(1, run?.alreadySaved)
        assertEquals(1, env.repo.all.value.size)
        assertIs<ProcessingNotice.AlreadySaved>(env.pipeline.state.value.notice)
    }

    @Test
    fun aDestinationThatIsNotASafeLinkIsIgnored() = runTest {
        sites.http.enqueue(redirect("http://user:pw@shop.example:${sites.http.port}/x"))
        env.pipeline.submit(SaveRequest("http://bit.ly:${sites.http.port}/abc", SaveSource.SHARE))
        env.pipeline.runQueue()
        // The fetch layer refuses or the resolver ignores it: either way the stored address has no password.
        env.repo.all.value.forEach { assertTrue("pw" !in it.url) }
    }
}
