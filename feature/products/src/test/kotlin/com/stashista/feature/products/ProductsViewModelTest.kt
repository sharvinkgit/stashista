package com.stashista.feature.products

import androidx.lifecycle.SavedStateHandle
import com.stashista.core.model.LinkSort
import com.stashista.core.model.Load
import com.stashista.core.model.StepRange
import com.stashista.core.model.StockFilter
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkRepository
import android.os.Looper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.robolectric.Shadows.shadowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProductsViewModelTest {
    private fun services() = FakeAppServices().also { s -> runBlocking { (s.links as FakeLinkRepository).update { sampleProducts } } }

    @Test fun searchSortStockCategoryAndSliderComeBackFromSavedState() = runBlocking {
        val handle = SavedStateHandle()
        val first = ProductsViewModel(services(), handle)
        val full = StepRange.of(64_990.0)!!
        first.setQuery("a")
        first.setSort(LinkSort.PRICE_LOW)
        first.setStock(StockFilter.IN_STOCK)
        first.select(productsMenu(sampleProducts, KEY_ALL).options[1].key)
        first.setRange(full.withLow(2))

        // A new ViewModel over the same saved state, as after the process was killed.
        val second = ProductsViewModel(services(), handle)
        val job = launch { second.view.collect {} } // keeps the ViewModel's state running
        var state = second.view.value.state
        var tries = 0
        while (tries++ < 200 && !(state.products is Load.Ready && state.price != null)) {
            shadowOf(Looper.getMainLooper()).idle()
            state = second.view.value.state
            delay(25)
        }
        job.cancel()
        assertEquals("a", state.query)
        assertEquals(LinkSort.PRICE_LOW, state.sort)
        assertEquals(StockFilter.IN_STOCK, state.stock)
        assertEquals(productsMenu(sampleProducts, KEY_ALL).options[1].key, state.menu.selectedKey)
        assertEquals(2, state.price!!.scale.low)
        assertTrue(state.price!!.scale.high == state.price!!.scale.stops.lastIndex)
    }
}
