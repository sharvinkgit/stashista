package com.stashista.feature.cart

import androidx.lifecycle.SavedStateHandle
import com.stashista.core.model.Failure
import com.stashista.core.model.Load
import com.stashista.core.model.SelectionState
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkOpener
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.Outcome
import com.stashista.core.ui.LinkAction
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
 * ViewModel level on purpose: the folder dialog holds a text field, which never goes idle under Robolectric,
 * so moving and tagging are tested here and not through the screen.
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

    @Test fun selectionComesBackFromSavedState() {
        val handle = SavedStateHandle()
        val first = CartViewModel(services(), handle)
        first.startSelecting()
        first.setSelection(SelectionState(setOf(2L, 3L)))
        assertEquals(setOf(2L, 3L), CartViewModel(services(), handle).selection.value!!.selectedIds)
        first.stopSelecting()
        assertNull(CartViewModel(services(), handle).selection.value)
    }

    @Test fun markOrderedClearsTheCartMarkAndStoresTheTime_h06() = runBlocking {
        val s = services()
        CartViewModel(s).markOrdered(setOf(1L))
        val row = until({ (s.links as FakeLinkRepository).all.value.single { it.id == 1L } }) { it.isOrder }
        assertTrue(row.isOrder && !row.inCart && row.orderedAt != null)
    }

    @Test fun undoingAnOrderMakesItAProductAgain_h06() = runBlocking {
        val s = services()
        OrdersViewModel(s).perform(LinkAction.REMOVE_FROM_ORDERS, setOf(11L))
        val row = until({ (s.links as FakeLinkRepository).all.value.single { it.id == 11L } }) { !it.isOrder }
        assertTrue(!row.isOrder && !row.inCart && row.orderedAt == null)
    }

    @Test fun shopHandOffGoesThroughTheOpenerAndAFailureBecomesAMessage_h04() = runBlocking {
        val s = services()
        val vm = CartViewModel(s)
        (s.opener as FakeLinkOpener).result = Outcome.Failed(Failure.INVALID_LINK)
        vm.openShop("javascript:alert(1)")
        assertEquals(listOf("javascript:alert(1)"), (s.opener as FakeLinkOpener).opened.map { it.first }) // the opener, not the screen, refuses it
        assertEquals(Failure.INVALID_LINK, vm.problem.value)
        vm.problemShown()
        assertNull(vm.problem.value)
    }

    @Test fun moveAndTagWorkOnSeveralRows() = runBlocking {
        val s = services()
        val vm = CartViewModel(s)
        vm.createFolder("Gifts")
        vm.move(setOf(1L, 2L), "Gifts")
        val moved = until({ (s.links as FakeLinkRepository).all.value.filter { it.folderPath == "Gifts" } }) { it.size == 2 }
        assertEquals(setOf(1L, 2L), moved.map { it.id }.toSet())
        vm.addToFolders(setOf(3L), setOf("Gifts"))
        val tagged = until({ (s.links as FakeLinkRepository).all.value.single { it.id == 3L } }) { t -> t.tags.any { it.folderPath == "Gifts" } }
        assertTrue(tagged.tags.any { it.folderPath == "Gifts" })
    }

    @Test fun deleteRemovesTheRows() = runBlocking {
        val s = services()
        OrdersViewModel(s).perform(LinkAction.DELETE, setOf(11L, 12L))
        until({ (s.links as FakeLinkRepository).all.value.size }) { it == 4 }
        assertTrue((s.links as FakeLinkRepository).all.value.none { it.isOrder })
    }
}
