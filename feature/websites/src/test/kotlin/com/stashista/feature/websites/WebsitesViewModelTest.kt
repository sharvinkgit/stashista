package com.stashista.feature.websites

import androidx.lifecycle.SavedStateHandle
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkSort
import com.stashista.core.model.Load
import com.stashista.core.model.StepRange
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkOpener
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakePriceService
import com.stashista.core.ui.LinkAction
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WebsitesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val services = FakeAppServices()

    @Before fun setUp() = kotlinx.coroutines.Dispatchers.setMain(dispatcher)
    @After fun tearDown() = kotlinx.coroutines.Dispatchers.resetMain()

    private val nike = site(1, "Nike | Just do it", "nike.com")
    private val amazon = site(2, "Amazon.in", "amazon.co.in")
    private val blog = site(3, "Notes on slow living", "blog.example.org")
    private val reel = social(4, "Idli that stays soft")
    private val product = site(5, "Running shoes", "nike.com", LinkCategory.PRODUCT, "Shopping/Products")

    private suspend fun seed(vararg links: LinkItem) = (services.links as FakeLinkRepository).update { it + links }

    private fun TestScope.model(handle: SavedStateHandle = SavedStateHandle()): WebsitesViewModel {
        val vm = WebsitesViewModel(services, handle, computeOn = dispatcher)
        vm.state.launchIn(backgroundScope) // a screen is collecting
        return vm
    }

    private val WebsitesViewModel.titles: List<String>
        get() = (state.value.sites as Load.Ready).value.map { it.title }

    @Test fun showsEverythingThatIsNotAProductNewestFirst_f14() = runTest(dispatcher) {
        seed(nike, amazon, blog, reel, product)
        val vm = model()
        advanceUntilIdle()
        assertEquals(listOf("Idli that stays soft", "Notes on slow living", "Amazon.in", "Nike | Just do it"), vm.titles)
    }

    @Test fun theListButtonHasTheSocialEntryAndOneEntryPerSite_f14() = runTest(dispatcher) {
        seed(nike, amazon, blog, reel)
        val vm = model()
        advanceUntilIdle()
        val menu = vm.state.value.menu
        assertEquals(listOf("all", "social"), menu.options.take(2).map { it.key })
        assertEquals(4, menu.options.first().count)
        assertEquals(listOf("Nike", "Amazon", "Example"), menu.options.drop(2).map { it.label }.sortedBy { listOf("Nike", "Amazon", "Example").indexOf(it) })
        vm.setCategory("social")
        advanceUntilIdle()
        assertEquals(listOf("Idli that stays soft"), vm.titles)
        vm.setCategory("f:websites/nike.com")
        advanceUntilIdle()
        assertEquals(listOf("Nike | Just do it"), vm.titles)
    }

    @Test fun aChosenListThatIsGoneFallsBackToAll_f14() = runTest(dispatcher) {
        seed(nike, reel)
        val vm = model()
        vm.setCategory("social")
        advanceUntilIdle()
        (services.links as FakeLinkRepository).update { list -> list.filter { it.id != 4L } }
        advanceUntilIdle()
        assertEquals("all", vm.state.value.menu.selectedKey)
        assertEquals(listOf("Nike | Just do it"), vm.titles)
    }

    @Test fun searchWaitsForTheTypingToPauseAndMatchesSiteNamesOnly_f15() = runTest(dispatcher) {
        seed(nike, amazon, blog)
        val vm = model()
        advanceUntilIdle()
        vm.setQuery("nike")
        advanceTimeBy(100)
        assertEquals(3, vm.titles.size)
        advanceTimeBy(200)
        advanceUntilIdle()
        assertEquals(listOf("Nike | Just do it"), vm.titles)
        vm.setQuery("slow living") // the page title, not a site name
        advanceTimeBy(300)
        advanceUntilIdle()
        assertTrue(vm.titles.isEmpty())
        vm.setQuery("")
        advanceUntilIdle() // clearing shows everything at once
        assertEquals(3, vm.titles.size)
    }

    @Test fun sortsNewestOldestTitleAndDomain_f17b() = runTest(dispatcher) {
        seed(nike, amazon, blog)
        val vm = model()
        advanceUntilIdle()
        vm.setSort(LinkSort.OLDEST); advanceUntilIdle()
        assertEquals(listOf("Nike | Just do it", "Amazon.in", "Notes on slow living"), vm.titles)
        vm.setSort(LinkSort.TITLE); advanceUntilIdle()
        assertEquals(listOf("Amazon.in", "Nike | Just do it", "Notes on slow living"), vm.titles)
        vm.setSort(LinkSort.DOMAIN); advanceUntilIdle()
        assertEquals(listOf("Amazon.in", "Notes on slow living", "Nike | Just do it"), vm.titles) // amazon.co.in, blog.example.org, nike.com
        assertEquals(LinkSort.DOMAIN, vm.state.value.sort)
    }

    @Test fun aPriceSortIsNotOfferedHere_f17b() {
        assertEquals(listOf(LinkSort.NEWEST, LinkSort.OLDEST, LinkSort.TITLE, LinkSort.DOMAIN), WebsiteSorts)
    }

    @Test fun thePriceSliderNeedsAKnownRangeAndStartsFull_f17() = runTest(dispatcher) {
        seed(nike, blog)
        val vm = model()
        advanceUntilIdle()
        assertNull(vm.state.value.price)
        services.sitePrices.put(shop("nike.com", 99.0, 15_000.0))
        advanceUntilIdle()
        val price = vm.state.value.price
        assertNotNull(price)
        assertTrue(price!!.scale.isFull)
        assertEquals("₹", price.currency)
        assertEquals(15_000.0, price.scale.stops.last(), 0.0)
        assertEquals(2, vm.titles.size)
    }

    @Test fun raisingTheLowHandleHidesCheapShopsAndUnknownOnes_f17() = runTest(dispatcher) {
        seed(nike, amazon, blog)
        services.sitePrices.put(shop("nike.com", 99.0, 15_000.0))
        services.sitePrices.put(shop("amazon.co.in", 10.0, 800.0))
        val vm = model()
        advanceUntilIdle()
        val full = vm.state.value.price!!.scale
        val stops = full.stops
        vm.setRange(full.withLow(stops.indexOfFirst { it >= 1_000.0 }))
        advanceUntilIdle()
        assertEquals(listOf("Nike | Just do it"), vm.titles) // amazon tops out below 1,000, the blog has no range
        vm.setRange(vm.state.value.price!!.scale.reset())
        advanceUntilIdle()
        assertEquals(3, vm.titles.size)
    }

    @Test fun lowHandleAtZeroKeepsUnknownShopsLast_f17() = runTest(dispatcher) {
        seed(nike, amazon, blog)
        services.sitePrices.put(shop("nike.com", 99.0, 15_000.0))
        services.sitePrices.put(shop("amazon.co.in", 10.0, 800.0))
        val vm = model()
        advanceUntilIdle()
        val full = vm.state.value.price!!.scale
        vm.setRange(full.withHigh(full.stops.indexOfFirst { it >= 1_000.0 }))
        advanceUntilIdle()
        // Newest first would be blog, amazon, nike; known ranges come before the unknown one.
        assertEquals(listOf("Amazon.in", "Nike | Just do it", "Notes on slow living"), vm.titles)
    }

    @Test fun valuesSurviveProcessDeath_e19() = runTest(dispatcher) {
        seed(nike, amazon, blog)
        services.sitePrices.put(shop("nike.com", 99.0, 15_000.0))
        val handle = SavedStateHandle()
        val first = model(handle)
        advanceUntilIdle()
        first.setQuery("nike"); first.setSort(LinkSort.TITLE); first.setCategory("f:websites/nike.com")
        val full = first.state.value.price!!.scale
        first.setRange(full.withLow(3))
        advanceTimeBy(300); advanceUntilIdle()
        val again = model(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        advanceTimeBy(300); advanceUntilIdle()
        val s = again.state.value
        assertEquals("nike", s.query)
        assertEquals(LinkSort.TITLE, s.sort)
        assertEquals("f:websites/nike.com", s.menu.selectedKey)
        assertEquals(3, s.price!!.scale.low)
        assertEquals("nike", again.typed.value)
    }

    @Test fun visibleShopsGetTheirRangeLookedUpAfter700Ms_f18() = runTest(dispatcher) {
        seed(nike, blog, reel)
        val vm = model()
        backgroundScope.launch { vm.watchShops() }
        advanceTimeBy(300)
        val price = services.prices as FakePriceService
        assertTrue(price.shopRanges.isEmpty())
        advanceTimeBy(600)
        assertEquals(listOf(listOf("blog.example.org", "nike.com")), price.shopRanges.map { it.toList() })
    }

    @Test fun openingALinkGoesThroughTheOpener() = runTest(dispatcher) {
        seed(nike)
        val vm = model()
        advanceUntilIdle()
        vm.act(LinkAction.OPEN, nike)
        advanceUntilIdle()
        assertEquals(listOf(nike.url), (services.opener as FakeLinkOpener).opened.map { it.first })
    }

    @Test fun deleteAndEditTitleReachTheLibrary() = runTest(dispatcher) {
        seed(nike, amazon)
        val vm = model()
        advanceUntilIdle()
        vm.editTitle(nike, "Nike store")
        vm.act(LinkAction.DELETE, amazon)
        advanceUntilIdle()
        assertEquals(listOf("Nike store"), vm.titles)
    }

    @Test fun selectionKeepsOnlyLinksThatAreStillShown() = runTest(dispatcher) {
        seed(nike, amazon)
        val vm = model()
        advanceUntilIdle()
        vm.startSelecting(); vm.toggle(1); vm.toggle(2)
        advanceUntilIdle()
        assertEquals(setOf(1L, 2L), vm.selectedIds())
        vm.act(LinkAction.DELETE, amazon)
        advanceUntilIdle()
        assertEquals(setOf(1L), vm.selectedIds())
        vm.deleteSelected()
        advanceUntilIdle()
        assertTrue(vm.titles.isEmpty())
        assertTrue(!vm.selecting.value)
    }

    @Test fun addingALinkTellsTheScreenWhatHappened() = runTest(dispatcher) {
        val vm = model()
        vm.add("https://example.com/a", null)
        advanceUntilIdle()
        assertEquals(Notice.Saved, vm.notice.value)
        vm.noticeShown()
        assertNull(vm.notice.value)
    }

    @Test fun moveAndAddToFoldersReachTheLibrary_e01() = runTest(dispatcher) {
        seed(nike)
        val vm = model()
        advanceUntilIdle()
        vm.addToFolders(setOf(1L), setOf("Reading"))
        advanceUntilIdle()
        assertEquals(listOf("Reading"), services.links.get(1)!!.tags.map { it.folderPath })
        vm.moveTo(setOf(1L), "Shopping")
        advanceUntilIdle()
        assertEquals("Shopping", services.links.get(1)!!.folderPath)
    }

    @Test fun movingAHandleHidesOtherCurrenciesAndCountsThem_f17() = runTest(dispatcher) {
        seed(nike, amazon, blog)
        services.sitePrices.put(shop("nike.com", 99.0, 15_000.0, "₹"))
        services.sitePrices.put(shop("blog.example.org", 5.0, 900.0, "₹"))
        services.sitePrices.put(shop("amazon.co.in", 5.0, 900.0, "$"))
        val vm = model()
        advanceUntilIdle()
        assertEquals(0, vm.view.value.hiddenOtherCurrency) // full range shows everything
        assertEquals(3, vm.titles.size)
        val full = vm.state.value.price!!.scale
        vm.setRange(full.withLow(1))
        advanceUntilIdle()
        assertEquals(1, vm.view.value.hiddenOtherCurrency)
        assertTrue("Amazon.in" !in vm.titles)
        vm.setCurrency("$")
        advanceUntilIdle()
        assertEquals(listOf("₹"), vm.view.value.state.price!!.currencies.filter { it == "₹" })
        assertEquals(2, vm.view.value.hiddenOtherCurrency)
    }
}
