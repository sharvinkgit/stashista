package com.stashista.core.domain

import com.stashista.core.domain.net.LocalSites
import com.stashista.core.domain.net.page
import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.Creator
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.fake.FakeCreatorRepository
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.fakeLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PARITY I02, I04, I10, G02, FIX-05, FIX-12: finding creators and reading their public profiles. */
class CreatorResolverTest {
    private val sites = LocalSites()
    private val links = FakeLinkRepository()
    private val creators = FakeCreatorRepository(links)
    private val clock = 50L * 24 * 3_600_000
    private val real = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dead = CoroutineScope(Job()).also { it.cancel() } // background launches do nothing: tests call the steps themselves

    @After
    fun close() {
        real.cancel()
        sites.close()
    }

    private fun resolver(scope: CoroutineScope = dead, oembed: Map<String, String> = emptyMap()) =
        CreatorResolver(scope, sites.client(), creators, links, HostThrottle(0), { clock }, oembed)

    private suspend fun stored(id: String, platform: String, path: String, updatedAt: Long = 0, followers: Long? = null, avatar: String? = null): Creator {
        val c = Creator(id, platform, id.substringAfter(':'), profileUrl = sites.httpUrl(path), updatedAt = updatedAt, followers = followers, avatarUrl = avatar)
        creators.upsert(c)
        return c
    }

    private fun local(url: String, title: String? = null, description: String? = null) =
        CreatorResolver.resolveLocal(url, ScrapeResult(finalUrl = url, title = title, description = description))

    // From the address and page details

    @Test
    fun instagramCreatorFromAReelAddress() {
        val c = local("https://www.instagram.com/chef.ana/reel/Cabc123/", title = "Chef Ana on Instagram: \"Soup\"")!!
        assertEquals(listOf("instagram:chef.ana", "chef.ana", "Chef Ana", "https://www.instagram.com/chef.ana/"), listOf(c.id, c.handle, c.displayName, c.profileUrl))
    }

    @Test
    fun instagramReservedWordsAreNotHandles() {
        assertNull(local("https://www.instagram.com/explore/"))
        assertNull(local("https://www.instagram.com/p/Cabc123/"))
        assertNull(local("https://www.instagram.com/reel/Cabc123/"))
    }

    @Test
    fun instagramCreatorFromPageText() {
        val c = local("https://www.instagram.com/reel/Cabc123/", description = "1K likes - chef.ana on May 3, 2025: \"Soup\"")!!
        assertEquals("instagram:chef.ana", c.id)
        assertEquals("instagram:bob", local("https://www.instagram.com/p/Cx/", title = "Bob (@bob) • Instagram photos and videos")!!.id)
    }

    @Test
    fun otherPlatformsFromTheAddress() {
        assertEquals("tiktok:dancer", local("https://www.tiktok.com/@dancer/video/123")!!.id)
        assertEquals("x:jack", local("https://x.com/jack/status/20")!!.id)
        assertNull(local("https://x.com/home"))
        assertEquals("threads:zed", local("https://www.threads.net/@zed/post/Cx")!!.id)
        assertEquals("youtube:chefana", local("https://www.youtube.com/@chefana/videos")!!.id)
        assertEquals("https://www.youtube.com/channel/UC123", local("https://www.youtube.com/channel/UC123")!!.profileUrl)
        assertEquals("pinterest:maker", local("https://www.pinterest.com/maker/")!!.id)
        assertNull(local("https://www.facebook.com/someone")) // no creator list for this app
        assertNull(local("https://shop.example/@someone"))
    }

    @Test
    fun aYouTubeVideoNamesItsChannelThroughTheScrapedAuthor() {
        val scraped = ScrapeResult(finalUrl = "u", authorName = "Chef Ana", authorUrl = "https://www.youtube.com/@chefana")
        val c = CreatorResolver.resolveLocal("https://www.youtube.com/watch?v=abcdefghijk", scraped)!!
        assertEquals(listOf("youtube:chefana", "Chef Ana"), listOf(c.id, c.displayName))
    }

    @Test
    fun theCreatorListFolders() {
        assertEquals("Social/Instagram/Users", CreatorResolver.creatorsFolderFor("Instagram"))
        assertEquals("Social/YouTube/Channels", CreatorResolver.creatorsFolderFor("YouTube"))
        assertEquals("YouTube", CreatorResolver.platformOfCreatorsFolder("Social/YouTube/Channels"))
        assertEquals("Instagram", CreatorResolver.platformOfCreatorsFolder("social/instagram/users/"))
        assertNull(CreatorResolver.platformOfCreatorsFolder("Social/Instagram"))
        assertTrue(FolderNormalizer.CREATOR_PLATFORMS.all { CreatorResolver.supports(it) })
    }

    // Network: oEmbed

    @Test
    fun oEmbedFillsInWhatTheAddressDoesNotSay() = runTest {
        sites.https.enqueue(page("""{"author_name":"Chef Ana","author_url":"https://www.youtube.com/@chefana"}""", "application/json"))
        val r = resolver(oembed = mapOf("YouTube" to sites.httpsUrl("/oembed")))
        val c = r.resolve("https://www.youtube.com/watch?v=abcdefghijk", null)!!
        assertEquals(listOf("youtube:chefana", "Chef Ana"), listOf(c.id, c.displayName))
        assertEquals(c, creators.get("youtube:chefana"))
        val asked = sites.https.takeRequest().url
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk", asked.queryParameter("url"))
    }

    @Test
    fun nothingIsAskedWhenTheAddressAndPageAlreadyGiveTheCreator() = runTest {
        val r = resolver(oembed = mapOf("TikTok" to sites.httpsUrl("/oembed")))
        val c = r.resolve("https://www.tiktok.com/@dancer/video/1", ScrapeResult("u", authorName = "Dancer D"))!!
        assertEquals("Dancer D", c.displayName)
        assertEquals(0, sites.http.requestCount)
    }

    @Test
    fun aBrokenOrHostileOEmbedAnswerGivesNoCreator() = runTest {
        sites.https.enqueue(page("[".repeat(40_000), "application/json"))
        val r = resolver(oembed = mapOf("YouTube" to sites.httpsUrl("/oembed")))
        assertNull(r.resolve("https://www.youtube.com/watch?v=abcdefghijk", null))
        assertTrue(creators.observeAll().first().isEmpty())
    }

    @Test
    fun aSavedLinkGetsItsCreatorWithoutLosingOtherEdits() = runTest {
        val url = "https://www.instagram.com/chef.ana/reel/Cabc123/"
        val id = links.save(fakeLink(url, "Soup", "Social/Instagram", LinkCategory.SOCIAL).copy(canonicalKey = CanonicalKeys.keyOf(url))).id
        assertEquals(1, resolver().resolveMissing())
        val link = links.get(id)!!
        assertEquals(listOf("instagram:chef.ana", "Soup"), listOf(link.creatorId, link.title))
        assertEquals(0, resolver().resolveMissing()) // nothing left without a creator
    }

    // Network: profiles

    @Test
    fun aProfileGivesFollowersPictureAndName() = runTest {
        stored("tiktok:dancer", "TikTok", "/@dancer")
        sites.http.enqueue(page("""<html><head><meta property="og:image" content="https://cdn.example/a.jpg"></head><body><script>{"followerCount":12345,"nickname":"Dancer D","avatarLarger":"https://cdn.example/big.jpg"}</script></body></html>"""))
        val c = resolver().refreshProfile("tiktok:dancer")!!
        assertEquals(listOf(12_345L, "https://cdn.example/big.jpg", "Dancer D", clock), listOf(c.followers, c.avatarUrl, c.displayName, c.updatedAt))
    }

    @Test
    fun anInstagramProfileCountComesFromItsDescription() = runTest {
        stored("instagram:anna", "Instagram", "/anna/")
        sites.http.enqueue(page("""<html><head><meta property="og:description" content="1.2M Followers, 300 Following, 45 Posts - See Instagram photos and videos from Anna Lee (@anna)"></head></html>"""))
        val c = resolver().refreshProfile("instagram:anna")!!
        assertEquals(listOf(1_200_000L, "Anna Lee"), listOf(c.followers, c.displayName))
    }

    @Test
    fun hostileProfileDataIsCleanedOrDropped() = runTest {
        stored("tiktok:evil", "TikTok", "/@evil")
        sites.http.enqueue(page("""<html><head><meta property="og:image" content="javascript:alert(1)"></head><body><script>{"followerCount":99999999999999,"nickname":"Eve‮evil"}</script></body></html>"""))
        val c = resolver().refreshProfile("tiktok:evil")!!
        assertNull(c.avatarUrl)
        assertNull(c.followers)
        assertTrue('‮' !in c.displayName.orEmpty())
    }

    @Test
    fun anUnreadableProfileKeepsWhatIsKnownAndRecordsTheTry() = runTest {
        stored("tiktok:dancer", "TikTok", "/@dancer", followers = 5, avatar = "https://cdn.example/a.jpg")
        sites.http.enqueue(page("<html><p>nothing</p></html>"))
        val c = resolver().refreshProfile("tiktok:dancer")!!
        assertEquals(listOf(5L, "https://cdn.example/a.jpg", clock), listOf(c.followers, c.avatarUrl, c.updatedAt))
    }

    @Test
    fun aHostThatSays403RestsSoTheNextProfileIsNotAsked() = runTest {
        stored("tiktok:a", "TikTok", "/@a")
        stored("tiktok:b", "TikTok", "/@b")
        sites.http.enqueue(MockResponse.Builder().code(403).setHeader("Content-Type", "text/html").body("blocked").build())
        val r = resolver()
        r.refreshProfile("tiktok:a")
        r.refreshProfile("tiktok:b")
        assertEquals(1, sites.http.requestCount)
        assertEquals(clock, creators.get("tiktok:b")!!.updatedAt) // the try is still recorded: no tight retry
    }

    @Test
    fun xProfilesAreNeverFetched() = runTest {
        stored("x:jack", "X", "/jack")
        val c = resolver().refreshProfile("x:jack")!!
        assertEquals(0, sites.http.requestCount)
        assertNull(c.followers)
    }

    @Test
    fun aPassReadsOnlyProfilesThatAreDue() = runTest {
        val week = CreatorResolver.STALE_AFTER_MS
        stored("tiktok:due", "TikTok", "/@due", updatedAt = 0)
        stored("tiktok:fresh", "TikTok", "/@fresh", updatedAt = clock - 3_600_000, followers = 1, avatar = "https://cdn.example/a.jpg")
        stored("tiktok:old", "TikTok", "/@old", updatedAt = clock - week - 1, followers = 1, avatar = "https://cdn.example/a.jpg")
        stored("tiktok:retry", "TikTok", "/@retry", updatedAt = clock - 3_600_000) // incomplete, but tried an hour ago
        repeat(2) { sites.http.enqueue(page("""<script>{"followerCount":7}</script>""")) }
        resolver(real).refreshSoon(null)
        creators.observeAll().first { list -> list.count { it.followers == 7L } == 2 }
        assertEquals(2, sites.http.requestCount)
        assertEquals(7L, creators.get("tiktok:due")!!.followers)
        assertEquals(7L, creators.get("tiktok:old")!!.followers)
    }
}
