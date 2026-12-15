package com.stashista.feature.websites

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.CategoryMenu
import com.stashista.core.model.CategoryOption
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkSort
import com.stashista.core.model.Load
import com.stashista.core.model.RangeFilter
import com.stashista.core.model.SelectionState
import com.stashista.core.model.StepRange
import com.stashista.core.model.WebsitesState
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkOpener
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.ui.LinkAction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1600dp-mdpi")
class WebsitesScreenTest {
    @get:Rule val rule = createComposeRule()

    private val nike = site(1, "Nike | Just do it", "nike.com")
    private val amazon = site(2, "Amazon.in", "amazon.co.in")
    private val reel = social(3, "Idli that stays soft")
    private val menu = CategoryMenu(
        listOf(CategoryOption("all", "", 3), CategoryOption("social", "", 1, "Social"), CategoryOption("f:websites/nike.com", "Nike", 1, "Websites/nike.com")),
    )

    private var query = ""
    private val taken = mutableListOf<Pair<LinkAction, Long>>()
    private val bulk = mutableListOf<Pair<LinkAction, Set<Long>>>()
    private val toggled = mutableListOf<Long>()
    private var added = 0
    private var cleared = 0
    private var started = 0

    private val actions = WebsitesActions(
        onQuery = { query = it },
        onLinkAction = { a, l -> taken += a to l.id },
        onSelectionAction = { a, ids -> bulk += a to ids },
        onToggle = { toggled += it },
        onAddLink = { added++ },
        onResetFilters = { cleared++ },
        onStartSelect = { started++ },
    )

    private fun show(
        state: WebsitesState = WebsitesState(Load.Ready(listOf(nike, amazon, reel)), menu = menu),
        typed: String = "",
        selecting: Boolean = false,
        selection: SelectionState = SelectionState(),
    ) {
        rule.setContent { StashistaTheme { WebsitesContent(state, typed, selecting, selection, actions) } }
        rule.waitForIdle()
    }

    @Test fun showsTheTitleAndEveryLinkThatIsNotAProduct_f14() {
        show()
        rule.onNodeWithText("Websites").assertExists()
        rule.onNodeWithText("Nike | Just do it").assertExists()
        rule.onNodeWithText("Amazon.in").assertExists()
        rule.onNodeWithText("Idli that stays soft").assertExists()
    }

    @Test fun theChosenListShowsNextToTheTitleAndTheButtonIsSpoken_e20() {
        show()
        rule.onNodeWithText("All websites").assertExists()
        rule.onNodeWithContentDescription("Choose a list, All websites selected").assertExists()
    }

    @Test fun theListButtonOffersAllSocialAndEachSite_f14() {
        show()
        rule.onNodeWithContentDescription("Choose a list, All websites selected").performClick()
        rule.onNode(hasText("Social") and hasAnyAncestor(isPopup())).assertExists()
        rule.onNode(hasText("Nike") and hasAnyAncestor(isPopup())).assertExists()
    }

    @Test fun showsTheShopPriceRangeOnWebsitesOnly_f16() {
        val ranges = mapOf("nike.com" to shop("nike.com", 99.0, 15_000.0, approximate = true))
        show(WebsitesState(Load.Ready(listOf(nike, reel)), menu = menu, ranges = ranges))
        rule.onNodeWithContentDescription("Shop prices ~₹99–₹15K").assertExists()
        rule.onAllNodesWithContentDescription("Shop prices", substring = true).assertCountEquals(1) // not on the social link
    }

    @Test fun theSortButtonOffersFourSortsAndReportsTheChoice_f17b() {
        var sort: LinkSort? = null
        rule.setContent { StashistaTheme { WebsitesContent(WebsitesState(Load.Ready(listOf(nike)), menu = menu), "", false, SelectionState(), WebsitesActions(onSort = { sort = it })) } }
        rule.onNodeWithContentDescription("Sort, Newest").performClick()
        rule.onNode(hasText("Price, low to high") and hasAnyAncestor(isPopup())).assertDoesNotExist()
        rule.onNode(hasText("Oldest") and hasAnyAncestor(isPopup())).assertExists()
        rule.onNode(hasText("Site A to Z") and hasAnyAncestor(isPopup())).performClick()
        assertEquals(LinkSort.DOMAIN, sort)
    }

    @Test fun typingInTheSearchBoxReportsTheText_f15() {
        show()
        rule.onNodeWithText("Search website names").performTextInput("amazon")
        assertEquals("amazon", query)
    }

    @Test fun aSearchWithNoMatchNamesTheTextAndOffersClear_f15() {
        show(WebsitesState(Load.Ready(emptyList()), query = "flat", menu = menu), typed = "flat")
        rule.onNodeWithText("No site called “flat”.").assertExists()
        rule.onNodeWithText("Clear search").performClick()
        assertEquals("", query)
    }

    @Test fun anEmptyLibraryAsksForTheFirstLink() {
        show(WebsitesState(Load.Ready(emptyList()), menu = CategoryMenu(listOf(CategoryOption("all", "", 0)))))
        rule.onNodeWithText("No websites yet.").assertExists()
        rule.onNodeWithText("Search website names").assertDoesNotExist()
        rule.onNodeWithText("Add link").performClick()
        assertEquals(1, added)
    }

    @Test fun anEmptyListInsideAChosenSiteOffersShowAll() {
        val chosen = menu.copy(selectedKey = "f:websites/nike.com")
        show(WebsitesState(Load.Ready(emptyList()), menu = chosen))
        rule.onNodeWithText("Nothing in Nike.").assertExists()
        rule.onNodeWithText("Show all websites").performClick()
        assertEquals(1, cleared)
    }

    @Test fun loadingAndErrorStayInsideTheTab() {
        var retried = 0
        rule.setContent {
            StashistaTheme {
                WebsitesContent(WebsitesState(Load.Failed(com.stashista.core.model.Failure.STORAGE)), "", false, SelectionState(), WebsitesActions(onRetry = { retried++ }))
            }
        }
        rule.onNodeWithText("Websites could not be loaded.").assertExists()
        rule.onNodeWithText("Try again").performClick()
        assertEquals(1, retried)
    }

    @Test fun tappingATileOpensItAndLongPressOpensTheMenu_e01() {
        show()
        rule.onNodeWithText("Nike | Just do it").performClick()
        assertEquals(listOf(LinkAction.OPEN to 1L), taken)
        rule.onNodeWithText("Amazon.in").performTouchInput { longClick() }
        rule.onNodeWithText("Open in external browser").assertExists()
        rule.onNodeWithText("Edit title").assertExists()
        rule.onNodeWithText("Move to Products").assertExists()
        rule.onNodeWithText("Move to Websites").assertDoesNotExist() // it already is one
        rule.onNodeWithText("Add to cart").assertDoesNotExist() // not a product
        rule.onNodeWithText("Open in external browser").performClick()
        assertEquals(LinkAction.OPEN_EXTERNAL to 2L, taken.last())
    }

    @Test fun aSocialLinkCanMoveToWebsitesFromTheMenu_e01() {
        show()
        rule.onNodeWithText("Idli that stays soft").performTouchInput { longClick() }
        rule.onNodeWithText("Move to Websites").assertExists()
        rule.onNodeWithText("Move to Products").assertDoesNotExist() // social links are never products
    }

    @Test fun selectingShowsTheCountTicksTilesAndOffersTheBulkActions() {
        show(selecting = true, selection = SelectionState(setOf(1L)))
        rule.onNodeWithText("1 selected").assertExists()
        rule.onNodeWithContentDescription("Delete").assertExists()
        rule.onNodeWithContentDescription("Move to folder").assertExists()
        rule.onNodeWithText("Search website names").assertDoesNotExist()
        rule.onNodeWithText("Amazon.in").performClick()
        assertEquals(listOf(2L), toggled)
        assertTrue(taken.isEmpty()) // a tap while selecting never opens
        rule.onNodeWithContentDescription("Delete").performClick()
        assertEquals(listOf(LinkAction.DELETE to setOf(1L)), bulk)
    }

    @Test fun theSelectButtonStartsSelecting() {
        show()
        rule.onNodeWithText("Select").performClick()
        assertEquals(1, started)
    }

    @Test fun thePriceButtonOnlyAppearsWhenAShopHasARange_f17() {
        show()
        rule.onNodeWithText("Price").assertDoesNotExist()
    }

    @Test fun thePriceButtonOpensTheTwoHandleSliderAtFullRange_f17() {
        val scale = StepRange.of(15_000.0)!!
        show(WebsitesState(Load.Ready(listOf(nike)), menu = menu, price = RangeFilter(scale, "₹", listOf("₹"))))
        rule.onNodeWithText("Price").performClick()
        rule.onNodeWithText("Showing prices").assertExists()
        rule.onNode(hasText("All, ₹0 – ₹15,000", substring = true)).assertExists()
    }

    // The whole screen, built on FakeAppServices (the real wiring is P2-17).

    @Test fun theScreenReadsTheLibraryAndOpensALinkThroughTheOpener() {
        val services = FakeAppServices()
        runBlocking { (services.links as FakeLinkRepository).update { it + listOf(nike, amazon, reel) } }
        rule.setContent { StashistaTheme { WebsitesScreen(services) } }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Nike | Just do it").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Amazon.in").assertExists()
        rule.onNodeWithText("Nike | Just do it").performClick()
        assertEquals(listOf(nike.url), (services.opener as FakeLinkOpener).opened.map { it.first })
    }

    @Test fun theScreenShowsAShopRangeFromTheCache_f16() {
        val services = FakeAppServices()
        runBlocking {
            (services.links as FakeLinkRepository).update { it + nike }
            services.sitePrices.put(shop("www.nike.com", 99.0, 15_000.0))
        }
        rule.setContent { StashistaTheme { WebsitesScreen(services) } }
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Shop prices ₹99–₹15K").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun theScreenMovesALinkToAnotherFolder_e01() {
        val services = FakeAppServices()
        runBlocking {
            (services.links as FakeLinkRepository).update { it + nike }
            services.folders.ensure("Reading")
        }
        rule.setContent { StashistaTheme { WebsitesScreen(services) } }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Nike | Just do it").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Nike | Just do it").performTouchInput { longClick() }
        rule.onNodeWithText("Move to folder").performClick()
        rule.onNodeWithText("Reading").performClick()
        rule.onNodeWithText("Done").performClick()
        rule.waitUntil(5_000) { runBlocking { services.links.get(1)?.folderPath } == "Reading" }
    }
}
