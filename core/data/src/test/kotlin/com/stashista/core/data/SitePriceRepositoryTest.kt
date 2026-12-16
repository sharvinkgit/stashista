package com.stashista.core.data

import app.cash.turbine.test
import com.stashista.core.model.RangeSource
import com.stashista.core.model.SitePriceRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SitePriceRepositoryTest {
    private val day = 24 * 60 * 60 * 1000L

    private fun range(domain: String = "shop.example", source: RangeSource = RangeSource.SHOPIFY, at: Long = 0, min: Double = 10.0, max: Double = 99.0) =
        SitePriceRange(domain, min, max, "INR", source, false, at)

    @Test
    fun aRangeIsStoredUnderTheDomainWithoutWww_andARangeBackwardsIsTurnedRound() = envTest { e ->
        e.sitePrices.put(range("WWW.Shop.example", min = 99.0, max = 10.0))
        e.sitePrices.observeAll().test {
            val r = awaitItem().getValue("shop.example")
            assertEquals(10.0, r.min, 0.0)
            assertEquals(99.0, r.max, 0.0)
            assertEquals(RangeSource.SHOPIFY, r.source)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aDomainWithoutARangeIsDue_g13() = envTest { e -> assertTrue(e.sitePrices.isDue("new.example", 0)) }

    @Test
    fun aRangeIsFreshForSevenDays_g13() = envTest { e ->
        e.sitePrices.put(range(at = 1_000))
        assertFalse(e.sitePrices.isDue("www.shop.example", 1_000 + 7 * day - 1))
        assertTrue(e.sitePrices.isDue("shop.example", 1_000 + 7 * day))
    }

    @Test
    fun anAiRangeIsFreshForThirtyDays_g13() = envTest { e ->
        e.sitePrices.put(range(source = RangeSource.AI, at = 1_000))
        assertFalse(e.sitePrices.isDue("shop.example", 1_000 + 29 * day))
        assertTrue(e.sitePrices.isDue("shop.example", 1_000 + 30 * day))
    }

    @Test
    fun failuresWaitOneTwoFourThenSevenDays_g13() = envTest { e ->
        var t = 1_000L
        for (wait in listOf(1L, 2L, 4L, 7L, 7L)) {
            e.sitePrices.recordFailure("shop.example", t)
            assertFalse(e.sitePrices.isDue("shop.example", t + wait * day - 1))
            assertTrue(e.sitePrices.isDue("shop.example", t + wait * day))
            t += wait * day
        }
    }

    @Test
    fun aStoredRangeEndsTheWaiting_g13() = envTest { e ->
        e.sitePrices.recordFailure("shop.example", 1_000)
        e.sitePrices.recordFailure("shop.example", 1_000)
        e.sitePrices.put(range(at = 0))
        assertTrue(e.sitePrices.isDue("shop.example", 7 * day))
        e.sitePrices.recordFailure("shop.example", 7 * day) // counting starts again at one day
        assertTrue(e.sitePrices.isDue("shop.example", 8 * day))
    }

    @Test
    fun aFailureAlsoHoldsBackAStaleRange_g13() = envTest { e ->
        e.sitePrices.put(range(at = 0))
        e.sitePrices.recordFailure("shop.example", 10 * day)
        assertFalse(e.sitePrices.isDue("shop.example", 10 * day + 1))
        assertTrue(e.sitePrices.isDue("shop.example", 11 * day))
    }
}
