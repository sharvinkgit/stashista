package com.stashista.core.domain

import com.stashista.core.domain.net.LocalSites
import com.stashista.core.domain.net.page
import com.stashista.core.model.Creator
import com.stashista.core.model.Failure
import com.stashista.core.model.Outcome
import com.stashista.core.model.fake.FakeCreatorRepository
import com.stashista.core.model.fake.FakeLinkRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** PARITY I09: adding a site to a creator and fetching a profile picture, both from untrusted pages. */
class CreatorServiceTest {
    @get:Rule val tmp = TemporaryFolder()
    private val sites = LocalSites(listOf("ana.example"))
    private val links = FakeLinkRepository()
    private val creators = FakeCreatorRepository(links)
    private val http = sites.client()

    @After fun close() = sites.close()

    private fun service() = DefaultCreatorService(
        CreatorResolver(CoroutineScope(Job()).also { it.cancel() }, http, creators, links, HostThrottle(0)),
        creators, http, HostThrottle(0), { tmp.root },
    )

    private suspend fun creator() = Creator("instagram:ana", "instagram", "ana", profileUrl = sites.httpUrl("/ana")).also { creators.upsert(it) }

    @Test
    fun aReadableSiteIsAddedAndMarkedAsAddedByTheUser() = runTest {
        creator()
        sites.http.enqueue(page("<html><title>Ana's shop</title></html>"))
        assertEquals(Outcome.Ok(Unit), service().addSite("instagram:ana", sites.httpUrl("/", "ana.example")))
        val site = creators.observeSites(setOf("instagram:ana")).first().single()
        assertTrue(site.addedByUser)
        assertEquals("ana.example", site.domain)
    }

    @Test
    fun adultUnclearUnsafeAndSocialSitesAreRefused() = runTest {
        creator()
        val s = service()
        assertEquals(Outcome.Failed(Failure.SITE_BLOCKED), s.addSite("instagram:ana", "https://some-porn-site.example/"))
        sites.http.enqueue(page("<html><meta name=\"rating\" content=\"RTA-5042-1996-1400-1577-RTA\"></html>"))
        assertEquals(Outcome.Failed(Failure.SITE_BLOCKED), s.addSite("instagram:ana", sites.httpUrl("/", "ana.example")))
        sites.http.enqueue(page("nope").let { mockwebserver3.MockResponse.Builder().code(500).build() })
        assertEquals(Outcome.Failed(Failure.SITE_BLOCKED), s.addSite("instagram:ana", sites.httpUrl("/x", "ana.example")))
        assertEquals(Outcome.Failed(Failure.INVALID_LINK), s.addSite("instagram:ana", "javascript:alert(1)"))
        assertEquals(Outcome.Failed(Failure.INVALID_LINK), s.addSite("instagram:ana", "https://www.instagram.com/ana/"))
        assertEquals(Outcome.Failed(Failure.NOT_FOUND), s.addSite("instagram:nobody", sites.httpUrl("/")))
        assertTrue(creators.observeSites(setOf("instagram:ana")).first().isEmpty())
    }

    @Test
    fun theProfilePictureIsFetchedToATemporaryFile() = runTest {
        sites.http.enqueue(page("<html><meta property=\"og:image\" content=\"/pic.png\"></html>"))
        sites.http.enqueue(page("PNGDATA", type = "image/png"))
        val path = assertIs<Outcome.Ok<String>>(service().fetchProfilePhoto(sites.httpUrl("/ana", "ana.example"))).value
        assertEquals("PNGDATA", File(path).readText())
        assertTrue(File(path).parentFile == tmp.root)
    }

    @Test
    fun aPageWithoutAPictureIsBlocked() = runTest {
        sites.http.enqueue(page("<html><title>x</title></html>"))
        assertEquals(Outcome.Failed(Failure.SITE_BLOCKED), service().fetchProfilePhoto(sites.httpUrl("/ana", "ana.example")))
    }
}
