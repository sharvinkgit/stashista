package com.stashista.core.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** One search matcher for Home, Products and Websites (PARITY E18, F03, F09, F15). */
class LinkMatcherTest {

    private fun link(
        title: String = "Running shoes",
        description: String = "Light and fast",
        domain: String = "shop.example.com",
        url: String = "https://shop.example.com/p/42?utm_source=mail",
    ) = LinkItem(
        url = url, canonicalKey = url, title = title, description = description, domain = domain,
        category = LinkCategory.WEBSITE, folderPath = "Websites", createdAt = 0, updatedAt = 0,
    )

    private fun home(query: String, item: LinkItem = link()) = LinkMatcher.of(query, LinkMatcher.Scope.HOME)(item)
    private fun products(query: String, item: LinkItem = link()) = LinkMatcher.of(query, LinkMatcher.Scope.PRODUCTS)(item)
    private fun websites(query: String, item: LinkItem) = LinkMatcher.of(query, LinkMatcher.Scope.WEBSITES)(item)

    @Test
    fun homeSearchesTitleDescriptionDomainAndUrl_e18() {
        assertTrue(home("running"))
        assertTrue(home("FAST"))
        assertTrue(home("example"))
        assertTrue(home("utm_source"))
        assertTrue(home(""))
        assertTrue(home("   "))
        assertFalse(home("boots"))
    }

    @Test
    fun everyWordMustMatchSomewhere_e18() {
        assertTrue(home("shoes light"))
        assertTrue(home("  shoes\t example  "))
        assertFalse(home("shoes boots"))
        val sixteen = List(16) { "shoes" }.joinToString(" ")
        assertTrue(home("$sixteen nothing-like-this")) // words after the 16th are ignored
        assertFalse(home("nothing-like-this $sixteen"))
    }

    @Test
    fun productsSearchTitleDescriptionAndShopOnly_f09() {
        assertTrue(products("running"))
        assertTrue(products("light"))
        assertTrue(products("example"))
        assertFalse(products("utm_source")) // no URL noise
    }

    @Test
    fun websitesSearchSiteNamesOnly_f15() {
        val nike = link(title = "Nike | Just do it", domain = "nike.com", url = "https://nike.com/")
        assertTrue(websites("nike", nike))
        assertFalse(websites("just", nike)) // the rest of the title is not the site name

        val article = link(title = "Best running shoes for 2026", domain = "blog.example.org", url = "https://blog.example.org/best")
        assertFalse(websites("running", article)) // a long title is not a name
        assertTrue(websites("example", article))
        assertFalse(websites("best", article)) // only in the title and the URL

        assertTrue(websites("zara", link(title = "Zara", domain = "zara.com")))
        assertTrue(websites("amazon", link(title = "Amazon.in deals - big sale", domain = "amzn.to")))
        assertTrue(websites("amazon", link(title = "Deals page here and more", domain = "amzn.to"))) // via SiteNames
        assertTrue(websites("big sale", link(title = "Big Sale Shop", domain = "x.example")))
    }
}
