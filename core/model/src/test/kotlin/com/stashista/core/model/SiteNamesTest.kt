package com.stashista.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

/** PLAN section 7. Display only: folders keep `Websites/<domain>`, received links show the real host. */
class SiteNamesTest {

    private fun name(expected: String, domain: String) = assertEquals(expected, SiteNames.nameOf(domain), "nameOf($domain)")

    @Test
    fun prefixesCaseAndFinalDotAreIgnored() {
        name("GitHub", "www.github.com")
        name("YouTube", "m.youtube.com")
        name("X", "mobile.twitter.com")
        name("Example", "example.com.")
        name("Example", "WWW.Example.COM")
        name("", "")
        name("", "   ")
    }

    @Test
    fun addressesStayAsTheyAre() {
        name("192.168.1.10", "192.168.1.10")
        name("localhost", "localhost")
        name("localhost", "LOCALHOST")
        name("::1", "::1")
        name("[::1]", "[::1]")
    }

    @Test
    fun knownBrandsAlsoOnSubDomainsAndShortHosts() {
        name("YouTube", "youtu.be")
        name("YouTube", "music.youtube.com")
        name("X", "x.com")
        name("X", "twitter.com")
        name("X", "t.co")
        name("Telegram", "t.me")
        name("WhatsApp", "wa.me")
        name("WhatsApp", "web.whatsapp.com")
        listOf("amazon.in", "amazon.co.uk", "amazon.com", "www.amazon.de", "amzn.to", "amzn.in", "smile.amazon.com").forEach { name("Amazon", it) }
        name("BBC", "bbc.co.uk")
        name("BBC", "www.bbc.com")
        name("IKEA", "ikea.com")
        name("H&M", "www2.hm.com")
        name("eBay", "ebay.co.uk")
        name("GitHub", "github.com")
        name("LinkedIn", "in.linkedin.com")
        name("Instagram", "instagr.am")
        name("Reddit", "redd.it")
        name("Pinterest", "pin.it")
        name("Pinterest", "in.pinterest.com")
    }

    @Test
    fun hostingServicesUseTheSubDomain() {
        name("Shop", "shop.myshopify.com")
        name("My-Blog", "my-blog.blogspot.com")
        name("Foo", "foo.blogspot.co.uk")
        name("Alice", "alice.wordpress.com")
        name("Octocat", "octocat.github.io")
        name("Writer", "writer.substack.com")
        name("Art", "www.art.tumblr.com")
        name("Me", "me.wixsite.com")
        name("GitHub", "github.io") // no sub-domain: the service itself
    }

    @Test
    fun otherSitesUseTheRegistrableName() {
        name("Example", "example.co.in")
        name("Example", "sub.example.org")
        name("Nykaa-Fashion", "nykaafashion-x.nykaa-fashion.com")
        name("Intranet", "intranet")
        name("Paypal", "paypal.example") // not the PayPal brand spelling: an unknown site
        name("Evil", "amazon.evil.com") // a brand in a sub-domain never names the site
        name("xn--e1afmkfd", "xn--e1afmkfd.xn--p1ai") // never turned into look-alike letters
    }

    @Test
    fun sameNameOnDifferentSitesIsReported() {
        assertEquals(
            setOf("amazon.in", "amazon.com", "www.amazon.in"),
            SiteNames.ambiguous(listOf("amazon.in", "amazon.com", "github.com", "www.amazon.in")),
        )
        assertEquals(emptySet(), SiteNames.ambiguous(listOf("amazon.in", "www.amazon.in", "github.com")))
    }
}
