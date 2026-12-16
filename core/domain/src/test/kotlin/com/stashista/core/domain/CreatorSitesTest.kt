package com.stashista.core.domain

import com.stashista.core.domain.net.LocalSites
import com.stashista.core.domain.net.page
import com.stashista.core.domain.net.redirect
import com.stashista.core.model.Creator
import com.stashista.core.model.CreatorSite
import com.stashista.core.model.SiteKind
import com.stashista.core.model.fake.FakeCreatorRepository
import com.stashista.core.model.fake.FakeLinkRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PHASE4_DESIGN 8: which web links of a creator's bio become the creator's sites. */
class CreatorSitesTest {
    private val local = LocalSites(listOf("blog.example", "adult.example", "ana.example", "lewd.popular.example"))
    private val filter = AdultSiteFilter(setOf("adult.example"), setOf("porn"))
    private val classifier = CreatorSites(local.client(), HostThrottle(0), filter, popular = setOf("popular.example"))
    private val shopPage = "<html><title>Shop</title><script src=\"https://cdn.shopify.com/s/x.js\"></script></html>"

    @After fun close() = local.close()

    private suspend fun classify(vararg links: String) = classifier.classify("instagram:ana", links.toList())

    @Test
    fun aShopPageIsKeptAsShop() = runTest {
        local.http.enqueue(page(shopPage))
        val site = classify(local.httpUrl("/")).single()
        assertEquals(SiteKind.SHOP, site.kind)
        assertEquals("shop.example", site.domain)
        assertEquals(false, site.addedByUser)
    }

    @Test
    fun woocommerceAndProductMarkupCountAsShops() = runTest {
        local.http.enqueue(page("<html><body class=\"woocommerce\"></body></html>"))
        local.http.enqueue(page("<html><script type=\"application/ld+json\">{\"@type\":\"Product\",\"name\":\"x\"}</script></html>"))
        assertEquals(2, classify(local.httpUrl("/", "shop.example"), local.httpUrl("/", "ana.example")).size)
    }

    @Test
    fun anUnknownBlogIsDropped() = runTest {
        local.http.enqueue(page("<html><title>My blog</title><p>hello</p></html>"))
        assertTrue(classify(local.httpUrl("/", "blog.example")).isEmpty())
    }

    @Test
    fun aPopularSiteIsKeptWithoutBeingRead() = runTest {
        val site = classify("https://www.popular.example/me").single()
        assertEquals(SiteKind.POPULAR, site.kind)
        assertEquals("popular.example", site.domain)
        assertEquals(0, local.http.requestCount)
    }

    @Test
    fun aSubDomainOfAPopularSiteIsReadNotTrusted() = runTest {
        local.http.enqueue(page("<html><title>blog</title></html>"))
        assertTrue(classify("http://lewd.popular.example:${local.http.port}/").isEmpty())
        assertEquals(1, local.http.requestCount)
        assertEquals(1, classify("https://popular.example/", "https://www.popular.example/").size)
    }

    @Test
    fun theSharedBudgetStopsFurtherReads() = runTest {
        local.http.enqueue(page(shopPage))
        local.http.enqueue(page(shopPage))
        val found = classifier.classify("instagram:ana", listOf(local.httpUrl("/", "shop.example"), local.httpUrl("/", "ana.example")), ReadBudget(1))
        assertEquals(1, found.size)
        assertEquals(1, local.http.requestCount)
    }

    @Test
    fun aRedirectThroughAnAdultHostIsDropped() = runTest {
        local.http.enqueue(redirect(local.httpUrl("/", "adult.example")))
        local.http.enqueue(redirect(local.httpUrl("/shop", "shop.example")))
        local.http.enqueue(page(shopPage))
        assertTrue(classify(local.httpUrl("/go", "blog.example")).isEmpty())
    }

    @Test
    fun anUnreachableSiteIsDropped() = runTest {
        assertTrue(classify("https://nowhere.unreachable.example/").isEmpty())
        local.http.enqueue(mockwebserver3.MockResponse.Builder().code(500).build())
        assertTrue(classify(local.httpUrl("/", "shop.example")).isEmpty())
    }

    @Test
    fun socialLinksAndLinkInBioPagesAreNotSites() = runTest {
        assertTrue(classify("https://www.instagram.com/ana/", "https://linktr.ee/ana").isEmpty())
        assertEquals(0, local.http.requestCount)
    }

    @Test
    fun aPageThatLabelsItselfAdultIsDropped() = runTest {
        local.http.enqueue(page("<html><meta name=\"rating\" content=\"adult\">$shopPage</html>"))
        assertTrue(classify(local.httpUrl("/")).isEmpty())
    }

    @Test
    fun refreshStoresBioLinksAndSites_andKeepsTheUsersOwnSite() = runTest {
        val links = FakeLinkRepository()
        val creators = FakeCreatorRepository(links)
        val dead = CoroutineScope(Job()).also { it.cancel() }
        val resolver = CreatorResolver(dead, local.client(), creators, links, HostThrottle(0), sites = classifier)
        creators.upsert(Creator("instagram:ana", "Instagram", "ana", profileUrl = local.httpUrl("/ana", "ana.example")))
        creators.putSites("instagram:ana", listOf(CreatorSite(0, "instagram:ana", "https://mine.example/", "mine.example", SiteKind.SHOP, true)))
        local.http.enqueue(page("<html><div class=\"bio\"><a href=\"${local.httpUrl("/", "shop.example")}\">shop</a></div></html>"))
        local.http.enqueue(page(shopPage))

        val creator = resolver.refreshProfile("instagram:ana")!!
        assertEquals(listOf(local.httpUrl("/", "shop.example")), creator.bioLinks)
        val stored = creators.observeSites(setOf("instagram:ana")).first()
        assertEquals(setOf("mine.example", "shop.example"), stored.map { it.domain }.toSet())
        assertTrue(stored.single { it.domain == "mine.example" }.addedByUser)
    }
}
