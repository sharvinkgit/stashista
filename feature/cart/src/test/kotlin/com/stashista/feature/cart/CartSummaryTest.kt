package com.stashista.feature.cart

import com.stashista.core.model.Load
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CartSummaryTest {
    @Test fun addsTheSalePricesOfOneCurrencyAndCountsThePricedItems_h02() {
        val s = cartState(sampleCart)
        assertEquals("₹4,648", s.total) // 1,299 + 2,450 + 899; the lamp has no price
        assertEquals(3, s.pricedCount)
        assertFalse(s.mixedCurrencies)
        assertEquals(4, (s.items as Load.Ready).value.size)
    }

    @Test fun twoCurrenciesGiveNoTotal_h02() {
        val s = cartState(listOf(product(1, "a", "₹100"), product(2, "b", "$20")))
        assertNull(s.total)
        assertTrue(s.mixedCurrencies)
    }

    @Test fun noPriceAtAllGivesNoTotalAndIsNotMixed_h02() {
        val s = cartState(listOf(product(1, "a", null), product(2, "b", " ")))
        assertNull(s.total)
        assertFalse(s.mixedCurrencies)
        assertEquals(0, s.pricedCount)
    }

    @Test fun theLowerOfTwoPricesIsTheOneCounted_h02() {
        // Some pages swap sale and original; PriceDisplay puts the lower one first (v1.2 behaviour).
        assertEquals("₹500", cartState(listOf(product(1, "a", "₹900", original = "₹500"))).total)
    }

    @Test fun anEmptyCartHasNoTotal_h02() {
        val s = cartState(emptyList())
        assertNull(s.total)
        assertEquals(0, s.pricedCount)
    }

    @Test fun shopsAreGroupedByName_h04() {
        val shops = shopsOf(sampleCart)
        assertEquals(listOf("Shop", "Other"), shops.map { it.name })
        assertEquals(listOf("https://shop.example/p/1", "https://shop.example/p/3"), shops[0].urls)
    }
}
