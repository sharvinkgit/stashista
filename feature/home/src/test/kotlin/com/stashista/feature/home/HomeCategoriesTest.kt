package com.stashista.feature.home

import androidx.lifecycle.SavedStateHandle
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkSort
import com.stashista.core.model.Load
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeCategoriesTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun keys(links: List<com.stashista.core.model.LinkItem>) = homeMenu(links, KEY_ALL).options.map { it.key }

    @Test fun menuListsAllProductsWebsitesSocialThenAppsThenFolders_f04() {
        val menu = homeMenu(sampleLinks, KEY_ALL)
        assertEquals(
            listOf(KEY_ALL, KEY_PRODUCTS, KEY_WEBSITES, KEY_SOCIAL, "app:Instagram", "folder:Cooking", "folder:Cooking/South Indian", "folder:Travel"),
            menu.options.map { it.key },
        )
        assertEquals(listOf(6, 1, 3, 2, 2), menu.options.take(5).map { it.count })
    }

    @Test fun aFolderWithTheSameLinksAsAnEarlierEntryAppearsOnce_f04() {
        // Social/Instagram holds exactly the Instagram links; Social holds the same: neither becomes a folder entry.
        val folderKeys = keys(sampleLinks).filter { it.startsWith(FOLDER_PREFIX) }
        assertFalse("folder:Social" in folderKeys)
        assertFalse("folder:Social/Instagram" in folderKeys)
        // Shopping and Shopping/Kitchen hold the same single product, which Products already lists.
        assertFalse("folder:Shopping" in folderKeys)
    }

    @Test fun atMostTwelveFolders_f04() {
        val many = (1L..30).map { link(it, folderPath = "Folder$it") }
        assertEquals(12, keys(many).count { it.startsWith(FOLDER_PREFIX) })
    }

    @Test fun twoFoldersWithTheSameNameShowTheirPath_f04() {
        val links = listOf(
            link(1, folderPath = "A/Recipes"), link(2, folderPath = "A/Recipes"), link(6, folderPath = "A/Other"),
            link(3, folderPath = "B/Recipes"), link(4, folderPath = "B/Recipes"), link(5, folderPath = "B/Recipes"), link(7, folderPath = "B/Other"),
        )
        val labels = homeMenu(links, KEY_ALL).options.filter { it.key.endsWith("Recipes") }.map { it.label }
        assertEquals(listOf("B › Recipes", "A › Recipes"), labels)
    }

    @Test fun aGoneSelectionFallsBackToAll() {
        assertEquals(KEY_ALL, homeMenu(sampleLinks, "folder:Nowhere").selectedKey)
        assertEquals(KEY_PRODUCTS, homeMenu(sampleLinks, KEY_PRODUCTS).selectedKey)
    }

    @Test fun folderFilterTakesSubfolders() {
        val cooking = sampleLinks.filter(categoryFilter("folder:Cooking")).map { it.id }
        assertEquals(listOf(4L, 5L), cooking)
        assertEquals(listOf(1L, 2L), sampleLinks.filter(categoryFilter("app:Instagram")).map { it.id })
    }

    @Test fun homeSortsHaveNoPriceOrder_f02() {
        val links = listOf(link(1, "banana", "b.com", createdAt = 10), link(2, "Apple", "c.com", createdAt = 20), link(3, "cherry", "a.com", createdAt = 30))
        assertEquals(listOf(3L, 2L, 1L), sortLinks(links, LinkSort.NEWEST).map { it.id })
        assertEquals(listOf(1L, 2L, 3L), sortLinks(links, LinkSort.OLDEST).map { it.id })
        assertEquals(listOf(2L, 1L, 3L), sortLinks(links, LinkSort.TITLE).map { it.id })
        assertEquals(listOf(3L, 1L, 2L), sortLinks(links, LinkSort.DOMAIN).map { it.id })
        assertEquals(listOf(3L, 2L, 1L), sortLinks(links, LinkSort.PRICE_LOW).map { it.id })
        assertFalse(LinkSort.PRICE_LOW in HomeSorts)
    }

    private fun TestScope.model(): Pair<HomeViewModel, FakeLinkRepository> {
        val services = FakeAppServices()
        val repo = services.links as FakeLinkRepository
        val vm = HomeViewModel(services, work = dispatcher)
        vm.state.onEach { }.launchIn(backgroundScope)
        return vm to repo
    }

    @Test fun choosingAListFiltersAndTheSearchWaits250ms_f03() = runTest(dispatcher) {
        val (vm, repo) = model()
        repo.update { sampleLinks }
        advanceUntilIdle()
        assertEquals(6, vm.state.value.totalLinks)
        vm.select(KEY_PRODUCTS)
        advanceUntilIdle()
        assertEquals(listOf(3L), (vm.state.value.links as Load.Ready).value.map { it.id })
        vm.select(KEY_ALL)
        vm.setQuery("rasam")
        advanceTimeBy(200)
        assertEquals(6, (vm.state.value.links as Load.Ready).value.size)
        advanceTimeBy(100)
        assertEquals(listOf(2L), (vm.state.value.links as Load.Ready).value.map { it.id })
        assertEquals("rasam", vm.state.value.query)
    }

    @Test fun aDeletedListFallsBackToAll() = runTest(dispatcher) {
        val (vm, repo) = model()
        repo.update { sampleLinks }
        vm.select("folder:Travel")
        advanceUntilIdle()
        assertEquals(1, (vm.state.value.links as Load.Ready).value.size)
        repo.update { l -> l.filter { it.id != 6L } }
        advanceUntilIdle()
        assertEquals(KEY_ALL, vm.state.value.menu.selectedKey)
        assertEquals(5, (vm.state.value.links as Load.Ready).value.size)
        assertTrue(vm.state.value.menu.options.none { it.key == "folder:Travel" })
    }

    @Test fun searchSortAndListSurviveARestart() = runTest(dispatcher) {
        val services = FakeAppServices()
        (services.links as FakeLinkRepository).update { sampleLinks }
        val saved = SavedStateHandle()
        val first = HomeViewModel(services, saved, work = dispatcher)
        first.setQuery("idli")
        first.setSort(LinkSort.TITLE)
        first.select(KEY_PRODUCTS)
        val again = HomeViewModel(services, saved, work = dispatcher)
        again.state.onEach { }.launchIn(backgroundScope)
        advanceUntilIdle()
        assertEquals("idli", again.state.value.query)
        assertEquals(LinkSort.TITLE, again.state.value.sort)
        assertEquals(KEY_PRODUCTS, again.state.value.menu.selectedKey)
    }
}