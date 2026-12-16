package com.stashista.core.domain

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** PARITY G07: sold out from availability data, a disabled or missing buy button, and page text. */
class SoldOutTest {

    @Test
    fun jsonLdInStockWins() = assertFalse(readSample("jsonld-product.html").soldOut)

    @Test
    fun jsonLdOutOfStockIsSoldOut() {
        val r = readHtml(
            """<script type="application/ld+json">{"@type":"Product","name":"A","offers":{"price":"10","priceCurrency":"USD",
            "availability":"https://schema.org/OutOfStock"}}</script><button>Add to cart</button>""",
        )
        assertTrue(r.soldOut)
        assertEquals("$10", r.price)
    }

    @Test
    fun metaAvailabilityOutOfStock() = assertTrue(readSample("meta-price.html").soldOut)

    @Test
    fun aDisabledBuyButtonWithSoldOutTextIsSoldOut() = assertTrue(readSample("soldout-button.html").soldOut)

    @Test
    fun noBuyButtonAndUnavailableTextIsSoldOut() {
        val r = readSample("soldout-text.html")
        assertEquals("₹900", r.price)
        assertTrue(r.soldOut)
    }

    @Test
    fun anActiveBuyButtonMeansInStockEvenIfHiddenTextSaysSoldOut() = assertFalse(readSample("instock-hidden-soldout.html").soldOut)

    @Test
    fun aPageThatIsNotAProductIsNeverSoldOut() {
        val r = readHtml("<html><head><title>News</title></head><body><p>Tickets sold out in minutes</p></body></html>", "https://news.example/a")
        assertFalse(r.soldOut)
    }
}
