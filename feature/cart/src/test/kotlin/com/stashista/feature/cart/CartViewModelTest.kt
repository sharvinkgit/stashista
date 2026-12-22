package com.stashista.feature.cart

import com.stashista.core.model.Failure
import com.stashista.core.model.Load
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkOpener
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.Outcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The writes behind the rows; the menu and the selection bar are tested in :core:ui and through the screens.
 */
@RunWith(RobolectricTestRunner::class)
class CartViewModelTest {
    private fun services() = FakeAppServices().also { s -> runBlocking { (s.links as FakeLinkRepository).update { sampleCart + sampleOrders } } }

    private suspend fun <T> until(read: () -> T, ok: (T) -> Boolean): T {
        val timeout = 3_000L
        var v = read()
        var waited = 0L
        while (!ok(v) && waited < timeout) { delay(25); waited += 25; v = read() }
        return v
    }

    @Test fun cartHoldsOnlyItemsInTheCartWithTheirTotal() = runBlocking {
        val vm = CartViewModel(services())
        val job = launch(Dispatchers.Unconfined) { vm.state.collect {} }
        val state = until({ vm.state.value }) { it.items is Load.Ready }
        job.cancel()
        assertEquals(4, state.list()!!.size)
        assertEquals("₹4,648", state.total)
    }

    @Test fun markOrderedClearsTheCartMarkAndStoresTheTime_h06() = runBlocking {
        val s = services()
        CartViewModel(s).markOrdered(setOf(1L))
        val row = until({ (s.links as FakeLinkRepository).all.value.single { it.id == 1L } }) { it.isOrder }
        assertTrue(row.isOrder && !row.inCart && row.orderedAt != null)
    }

    @Test fun shopHandOffGoesThroughTheOpenerAndAFailureBecomesAMessage_h04() = runBlocking {
        val s = services()
        val vm = CartViewModel(s)
        (s.opener as FakeLinkOpener).result = Outcome.Failed(Failure.INVALID_LINK)
        vm.open("javascript:alert(1)")
        assertEquals(listOf("javascript:alert(1)"), (s.opener as FakeLinkOpener).opened.map { it.first }) // the opener, not the screen, refuses it
        assertEquals(Failure.INVALID_LINK, vm.problem.value)
        vm.problemShown()
        assertNull(vm.problem.value)
    }
}
