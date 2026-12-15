package com.stashista.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** PLAN section 6: one formatter for short numbers, slider labels and shown prices. */
class PriceDisplayTest {

    @Test
    fun shortNumbersAreRoundedDown() {
        fun c(expected: String, v: Double) = assertEquals(expected, PriceDisplay.short(v), "short($v)")
        // Moved from the v1.2 StepScale.compact pins.
        c("950", 950.0)
        c("0", 0.0)
        c("0", 0.4)
        c("13", 12.5)
        c("100", 99.99)
        c("1K", 999.6)
        c("1K", 1_000.0)
        c("1.2K", 1_200.0)
        c("1.2K", 1_250.0) // truncated, never rounded up
        c("1.9K", 1_999.0)
        c("1K", 1_050.0)
        c("1.1K", 1_100.0)
        c("15K", 15_000.0)
        c("48K", 48_000.0)
        c("48.9K", 48_999.0) // one decimal below 100K, cut
        c("100K", 100_000.0)
        c("999K", 999_999.0)
        c("1M", 1_000_000.0)
        c("1.2M", 1_299_999.0)
        c("2.5M", 2_500_000.0)
        c("3B", 3_000_000_000.0)
        c("1000B", 1e12)
        c("0", -5.0)
        c("0", Double.NaN)
    }

    @Test
    fun prices() {
        assertEquals("₹0", PriceDisplay.price(0.0, "₹"))
        assertEquals("₹64,990", PriceDisplay.price(64_990.0, "₹"))
        assertEquals("₹1,00,000", PriceDisplay.price(100_000.0, "₹"))
        assertEquals("$2,000", PriceDisplay.price(2_000.0, "$"))
        assertEquals("$0", PriceDisplay.price(0.0, "$"))
        assertEquals("AED 0", PriceDisplay.price(0.0, "AED"))
        assertEquals("500", PriceDisplay.price(500.0, null))
    }

    @Test
    fun priceLabels() {
        val full = StepRange.of(64_990.0)!!
        assertEquals("All, ₹0 – ₹64,990", PriceDisplay.priceLabel(full, "₹"))
        val moved = full.withLow(full.stops.indexOf(500.0)).withHigh(full.stops.indexOf(2_000.0))
        assertEquals("₹500 – ₹2,000", PriceDisplay.priceLabel(moved, "₹"))
    }

    @Test
    fun followerLabels() {
        val full = StepRange.of(3_000_000.0)!!
        assertEquals("Any number of followers", PriceDisplay.followerLabel(full))
        val moved = full.withLow(full.stops.indexOf(10_000.0)).withHigh(full.stops.indexOf(1_000_000.0))
        assertEquals("10K – 1M followers", PriceDisplay.followerLabel(moved))
    }

    @Test
    fun shownPrice_g10() {
        assertEquals(PriceDisplay.Shown("₹999", "₹1,999", 50), PriceDisplay.shown("₹999", "₹1,999"))
        assertEquals(PriceDisplay.Shown("₹999", "₹1,999", 50), PriceDisplay.shown("₹1,999", "₹999")) // swapped by the page
        assertEquals(PriceDisplay.Shown("₹999", null, null), PriceDisplay.shown("₹999", "₹999"))
        assertEquals(PriceDisplay.Shown("₹999", null, null), PriceDisplay.shown("₹999", null))
        assertEquals(PriceDisplay.Shown("₹1,999", null, null), PriceDisplay.shown(null, "₹1,999"))
        assertEquals(PriceDisplay.Shown("₹999", null, null), PriceDisplay.shown("₹999", "soon"))
        assertEquals(PriceDisplay.Shown("$999.99", "$1,000", null), PriceDisplay.shown("$999.99", "$1,000")) // under 1% off
        assertNull(PriceDisplay.shown(null, null))
        assertNull(PriceDisplay.shown("  ", ""))
    }
}
