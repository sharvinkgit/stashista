package com.stashista.feature.products

import com.stashista.core.model.LinkSort
import com.stashista.core.model.StockFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProductsFiltersTest {
    @Test fun menuListsSubfoldersOfShoppingProductsByCount_f13() {
        val menu = productsMenu(sampleProducts, KEY_ALL)
        assertEquals(listOf("All products", "Kitchen", "Tech", "Clothes"), menu.options.map { it.label })
        assertEquals(listOf(6, 3, 2, 1), menu.options.map { it.count })
    }

    @Test fun aMissingListFallsBackToAll() {
        assertEquals(KEY_ALL, productsMenu(sampleProducts, "folder:Shopping/Products/Gone").selectedKey)
    }

    @Test fun stockFilters_f08() {
        fun ids(f: StockFilter) = sampleProducts.filter { f.matches(it) }.map { it.id }
        assertEquals(listOf(4L), ids(StockFilter.SOLD_OUT))
        assertEquals(listOf(1L, 2L, 3L, 5L, 6L), ids(StockFilter.IN_STOCK))
        assertEquals(listOf(6L), ids(StockFilter.NO_PRICE))
    }

    @Test fun priceSortsKeepUnpricedLast_f07() {
        val low = sortProducts(sampleProducts.filter { it.id != 5L }, LinkSort.PRICE_LOW).map { it.id }
        assertEquals(listOf(4L, 1L, 2L, 3L, 6L), low)
        val high = sortProducts(sampleProducts.filter { it.id != 5L }, LinkSort.PRICE_HIGH).map { it.id }
        assertEquals(listOf(3L, 2L, 1L, 4L, 6L), high)
    }

    @Test fun nameSortIsCaseBlind_f07() {
        assertEquals("Cast iron pan", sortProducts(sampleProducts, LinkSort.TITLE).first().title)
    }

    @Test fun measureReadsTheShownPriceAndItsCurrency() {
        assertEquals("₹", measureOf(sampleProducts[0])?.currency)
        assertEquals(1299.0, measureOf(sampleProducts[0])?.min ?: 0.0, 0.0)
        assertNull(measureOf(sampleProducts[5]))
    }
}
