package com.stashista.core.domain

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** PARITY G05 and G06: where a price comes from, in which order, and when an original price counts. */
class PriceExtractionTest {

    @Test
    fun jsonLdOffersGivePriceAndListPrice() {
        val r = readSample("jsonld-product.html")
        assertEquals("₹1,299", r.price)
        assertEquals("₹1,999", r.originalPrice)
    }

    @Test
    fun metaTagsGiveAPriceWithCurrencyAndOriginalPrice() {
        val r = readSample("meta-price.html")
        assertEquals("€19.99", r.price)
        assertEquals("€29.99", r.originalPrice)
    }

    @Test
    fun shopSelectorsSkipTheStruckThroughAmazonPriceAndTakeTheMrp() {
        val r = readSample("selector-price.html", "https://www.amazon.in/Phone/dp/B0ABCDEFGH")
        assertEquals("₹64,999", r.price)
        assertEquals("₹79,999", r.originalPrice)
    }

    @Test
    fun wooCommerceDeletedPriceIsNotThePrice() {
        val r = readSample("woo-struck.html")
        assertEquals("$35", r.price)
        assertEquals("$50", r.originalPrice)
    }

    @Test
    fun inlineScriptJsonIsReadOnProductPages() {
        assertEquals("₹4,299", readSample("script-price.html").price)
    }

    @Test
    fun heuristicPriceTakesTheNewPriceNotTheOldOne() {
        assertEquals("₹1,250", readSample("heuristic-price.html").price)
    }

    @Test
    fun aPageThatIsNotAProductGetsNoPriceFromItsText() {
        val r = readSample("article.html", "https://blog.example/posts/coffee")
        assertNull(r.price)
        assertEquals("How to brew coffee", r.title)
    }

    @Test
    fun anOriginalPriceMustBeHigherButNotMoreThanTenTimes() {
        fun page(original: String) = readHtml(
            """<html><head><meta property="product:price:amount" content="100"><meta property="product:price:currency" content="INR">
            <meta property="product:original_price:amount" content="$original"><meta property="product:original_price:currency" content="INR"></head></html>""",
        )
        assertEquals("₹150", page("150").originalPrice)
        assertNull(page("100").originalPrice)
        assertNull(page("80").originalPrice)
        assertNull(page("1001").originalPrice)
        assertEquals("₹1,000", page("1000").originalPrice)
    }

    @Test
    fun hiddenPricesAreIgnored() {
        val r = readHtml(
            """<html><head><meta property="og:type" content="product"></head><body>
            <div class="product-price" style="display: none">₹1</div><div class="product-price">₹250</div></body></html>""",
        )
        assertEquals("₹250", r.price)
    }

    @Test
    fun scriptTextIsReadOnlyUpToItsLimit() {
        fun page(padding: Int) = readHtml(
            """<html><head><meta property="og:type" content="product"></head><body><script>${"/".repeat(padding)}
            {"offers": {"price": "250", "priceCurrency": "INR"}}</script></body></html>""",
        )
        assertEquals("₹250", page(1_000).price)
        assertNull(page(PageReader.MAX_SCRIPT_CHARS + 10).price) // a price after 600,000 characters is not looked for
    }
}
