package com.stashista.feature.websites

import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** PARITY F15: Websites search matches the site name or domain only. */
class SiteNameMatchTest {
    private fun hits(query: String, vararg links: LinkItem): List<Long> =
        links.filter(LinkMatcher.of(query, LinkMatcher.Scope.WEBSITES)).map { it.id }

    private val nike = site(1, "Nike | Just do it", "nike.com")
    private val amazon = site(2, "Wireless earbuds under 2000 rupees for every day use", "amazon.co.in")
    private val article = site(3, "How to make flat white coffee at home with a moka pot", "blog.example.org")
    private val home = site(4, "Flatpack", "flatpack.example")

    @Test fun nameBeforeASeparatorInTheTitleMatches_f15() {
        assertEquals(listOf(1L), hits("nike", nike, amazon, article))
        assertEquals(listOf(1L), hits("nike", site(1, "Nike - Just do it", "example.org"), amazon))
    }

    @Test fun theTextAfterTheSeparatorDoesNotMatch_f15() {
        assertTrue(hits("just do", nike).isEmpty())
    }

    @Test fun aShortTitleIsTheSiteName_f15() {
        assertEquals(listOf(4L), hits("flatpack", home, article))
        assertEquals(listOf(4L), hits("flat", home, article)) // the long article title is not searched
    }

    @Test fun aLongTitleAndTheDescriptionAreNeverSearched_f15() {
        val withText = site(5, "A very long page title about many different things", "shop.example", description = "great rasam recipe")
        assertTrue(hits("rasam", withText).isEmpty())
        assertTrue(hits("different", withText).isEmpty())
    }

    @Test fun theDomainMatches_f15() {
        assertEquals(listOf(2L), hits("amazon.co", amazon, nike))
        assertEquals(listOf(3L), hits("example.org", amazon, article))
    }

    @Test fun theBrandNameOfTheDomainMatches_f15() {
        // "Amazon" is the display name of amazon.co.in; nobody types the ".co.in".
        assertEquals(listOf(2L), hits("amazon", amazon, nike))
        assertEquals(listOf(2L), hits("AMAZON", amazon, nike))
    }

    @Test fun everyWordHasToMatch_f15() {
        assertEquals(listOf(1L), hits("nike com", nike, amazon))
        assertTrue(hits("nike amazon", nike, amazon).isEmpty())
    }

    @Test fun aBlankQueryMatchesEverything_f15() {
        assertTrue(LinkMatcher.of("  ", LinkMatcher.Scope.WEBSITES)(article))
    }

    @Test fun theTabSearchesWithTheSameRule_f15() {
        val view = siteView(listOf(nike, amazon, article), emptyMap(), Filters(query = "amazon"))
        assertEquals(listOf(2L), view.sites.map { it.id })
        assertFalse(siteView(listOf(nike), emptyMap(), Filters(query = "zzz")).sites.isNotEmpty())
    }
}
