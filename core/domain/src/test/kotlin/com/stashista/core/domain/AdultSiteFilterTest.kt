package com.stashista.core.domain

import com.stashista.core.domain.net.LocalSites
import com.stashista.core.domain.net.page
import com.stashista.core.domain.net.redirect
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** PHASE4_DESIGN 8, SECURITY_PLAN 9.5: adult creator sites are hidden; when unsure they are hidden too. */
class AdultSiteFilterTest {
    private val filter = AdultSiteFilter(setOf("adult.example", "other-adult.example"), setOf("porn", "sex", "nsfw"))
    private val sites = LocalSites(listOf("blog.example", "adult.example"))

    @After fun close() = sites.close()

    @Test
    fun listMatchesTheDomainAndItsSubDomains_notLookAlikes() {
        assertTrue(filter.isAdult("https://adult.example/x", null))
        assertTrue(filter.isAdult("https://www.adult.example/", null))
        assertTrue(filter.isAdult("https://a.b.adult.example/", null))
        assertFalse(filter.isAdult("https://notadult.example/", null))
        assertFalse(filter.isAdult("https://adult.example.com/", null))
    }

    @Test
    fun keywordsMatchWholeWordsOnly() {
        assertFalse(filter.isAdult("https://sexy-socks.example/", null))
        assertFalse(filter.isAdult("https://sussex.example/", null))
        assertTrue(filter.isAdult("https://best-sex-tips.example/", null))
        assertTrue(filter.isAdult("https://blog.example/category/nsfw/pics", null))
        assertTrue(filter.isAdult("https://blog.example/", "My NSFW diary"))
        assertFalse(filter.isAdult("https://blog.example/", "Essex travel"))
    }

    @Test
    fun theBundledListHasTheBigNamesAndNoMainstreamSites() {
        val bundled = AdultSiteFilter.bundled()
        assertTrue(bundled.isAdult("https://onlyfans.com/ana", null))
        assertTrue(bundled.isAdult("https://www.pornhub.com/", null))
        assertTrue(bundled.isAdult("https://sub.xvideos.com/", null))
        for (ok in listOf("youtube.com", "instagram.com", "x.com", "reddit.com", "patreon.com", "tumblr.com", "github.com", "amazon.com")) {
            assertFalse(bundled.isAdult("https://$ok/", null), ok)
        }
        val domains = AdultSiteFilter.resource("adult_domains.txt")
        assertTrue(domains.size in 250..350, "${domains.size}")
        assertTrue(domains.all { Regex("^[a-z0-9-]+(\\.[a-z0-9-]+)+$").matches(it) })
        assertTrue(AdultSiteFilter.resource("adult_words.txt").all { Regex("^[a-z0-9]+$").matches(it) })
    }

    @Test
    fun theRtaLabelIsRecognised() {
        assertTrue(filter.hasAdultLabel("<meta name=\"rating\" content=\"RTA-5042-1996-1400-1577-RTA\">"))
        assertTrue(filter.hasAdultLabel("<meta name=\"rating\" content=\"adult\">"))
        assertFalse(filter.hasAdultLabel("<meta name=\"rating\" content=\"general\">"))
    }

    private suspend fun kept(link: String) =
        CreatorSites(sites.client(), HostThrottle(0), filter, popular = emptySet()).classify("instagram:ana", listOf(link))

    @Test
    fun aShortLinkToAnAdultSiteIsHidden() = runTest {
        sites.http.enqueue(redirect(sites.httpUrl("/", "adult.example")))
        sites.http.enqueue(page("<html><title>x</title><script src=\"https://cdn.shopify.com/s.js\"></script></html>"))
        assertEquals(emptyList(), kept(sites.httpUrl("/s", "blog.example")))
    }

    @Test
    fun aShortLinkThatCannotBeReadIsHidden() = runTest {
        assertEquals(emptyList(), kept("https://bit.ly.unreachable.example/x"))
    }
}
