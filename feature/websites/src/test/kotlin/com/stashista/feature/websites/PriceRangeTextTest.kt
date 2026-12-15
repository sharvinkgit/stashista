package com.stashista.feature.websites

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** PARITY F16: the shop price range badge. */
class PriceRangeTextTest {
    @Test fun shortRangeWithSymbol_f16() = assertEquals("₹99–₹15K", rangeBadge(shop("a.com", 99.0, 15_000.0)))

    @Test fun approximateRangesStartWithATilde_f16() = assertEquals("~₹99–₹15K", rangeBadge(shop("a.com", 99.0, 15_000.0, approximate = true)))

    @Test fun oneValueWhenBothEndsReadTheSame_f16() {
        assertEquals("₹500", rangeBadge(shop("a.com", 500.0, 500.0)))
        assertEquals("₹1.2K", rangeBadge(shop("a.com", 1_210.0, 1_290.0)))
    }

    @Test fun aCodeGetsASpaceAndADollarDoesNot_f16() {
        assertEquals("AED 99–AED 500", rangeBadge(shop("a.com", 99.0, 500.0, "AED")))
        assertEquals("US$99–US$500", rangeBadge(shop("a.com", 99.0, 500.0, "US$")))
        assertEquals("$99–$500", rangeBadge(shop("a.com", 99.0, 500.0, "$")))
    }

    @Test fun noCurrencyShowsJustNumbers_f16() = assertEquals("99–500", rangeBadge(shop("a.com", 99.0, 500.0, null)))

    @Test fun theRangeIsFoundWithOrWithoutWww_f16() {
        val r = shop("shop.com", 1.0, 2.0)
        assertEquals(r, siteRangeFor(mapOf("shop.com" to r), "www.shop.com"))
        assertEquals(r, siteRangeFor(mapOf("www.shop.com" to r), "shop.com"))
        assertEquals(r, siteRangeFor(mapOf("shop.com" to r), "SHOP.com"))
        assertNull(siteRangeFor(mapOf("shop.com" to r), "other.com"))
        assertNull(siteRangeFor(mapOf("shop.com" to r), ""))
    }
}
