package com.stashista.core.domain

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** PHASE4_DESIGN 8: web links found on a public profile page. Pages are saved samples; the page is never trusted. */
class BioLinksTest {
    private fun sample(name: String) =
        checkNotNull(javaClass.getResourceAsStream("/bio/$name")).readBytes().toString(Charsets.UTF_8)

    @Test
    fun instagramExternalUrlAndDescriptionLinksAreFound_javascriptIsDropped() {
        val links = BioLinks.from("Instagram", sample("instagram-profile.html"), "https://www.instagram.com/ana/")
        assertEquals(listOf("https://ana.example/shop?a=1&b=2", "https://www.youtube.com/@ana"), links)
    }

    @Test
    fun youtubeLinksAreUnwrappedFromTheRedirectPage() {
        val links = BioLinks.from("YouTube", sample("youtube-channel.html"), "https://www.youtube.com/@ana")
        assertTrue("https://ana.example/store" in links, links.toString())
        assertTrue(links.none { "youtube.com/redirect" in it })
    }

    @Test
    fun jsonLdSameAsKeepsOnlyWebLinks() {
        val links = BioLinks.from("Instagram", sample("jsonld-person.html"), "https://www.instagram.com/ana/about")
        assertEquals(listOf("https://www.instagram.com/ana/", "https://ana.example/"), links)
    }

    @Test
    fun atMostThirtyLinksAreKept() {
        val html = "<div class=\"bio\">" + (1..60).joinToString("") { "<a href=\"https://site$it.example/\">x</a>" } + "</div>"
        val links = BioLinks.from("Instagram", html, "https://www.instagram.com/ana/")
        assertEquals(30, links.size)
        assertEquals("https://site1.example/", links.first())
    }

    @Test
    fun aLinkInBioPageGivesItsAnchors() {
        val links = BioLinks.fromLinkInBio(sample("linktree.html"), "https://linktr.ee/ana")
        assertEquals(listOf("https://ana.example/shop", "https://linktr.ee/relative", "https://www.instagram.com/ana/"), links)
    }

    @Test
    fun localAddressesAreSkippedAndGoogleRedirectsAreUnwrapped() {
        val html = "<div class=\"bio\"><a href=\"http://localhost/a\">1</a><a href=\"http://192.168.1.5/\">2</a>" +
            "<a href=\"http://[::1]/\">3</a><a href=\"https://www.google.com/url?q=https%3A%2F%2Fana.example%2Fx&sa=D\">4</a>" +
            "<a href=\"https://ok.example/\">5</a></div>"
        assertEquals(listOf("https://ana.example/x", "https://ok.example/"), BioLinks.from("Instagram", html, "https://www.instagram.com/ana/"))
    }

    @Test
    fun linkInBioHostsAreRecognised() {
        assertTrue(BioLinks.isLinkInBio("https://linktr.ee/ana"))
        assertTrue(BioLinks.isLinkInBio("https://ana.beacons.ai/"))
        assertFalse(BioLinks.isLinkInBio("https://notlinktr.ee.example/"))
    }
}
