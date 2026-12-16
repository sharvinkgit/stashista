package com.stashista.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryStatsTest {
    @Test fun countsEachKindOnceAndOrdersAreNotProducts() {
        val s = libraryStats(sampleLinks, sampleFolders, pending = 3)
        assertEquals(6, s.links)
        assertEquals(2, s.products) // link 3 is an order
        assertEquals(1, s.websites)
        assertEquals(2, s.social)
        assertEquals(3, s.pending)
        assertEquals(1, s.inCart)
        assertEquals(1, s.orders)
        assertEquals(2, s.folders)
        assertEquals(1, s.missingPrices)
    }

    @Test fun emptyLibraryIsAllZero() = assertEquals(LibraryStats(), libraryStats(emptyList(), emptyList(), 0))
}
