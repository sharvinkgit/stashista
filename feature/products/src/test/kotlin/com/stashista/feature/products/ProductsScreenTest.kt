package com.stashista.feature.products

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Failure
import com.stashista.core.model.Load
import com.stashista.core.model.OpenWith
import com.stashista.core.model.ProductsState
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkOpener
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakePriceService
import com.stashista.core.ui.LocalAppServices
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h2400dp")
class ProductsScreenTest {
    @get:Rule val rule = createComposeRule()

    private val services = FakeAppServices()
    private val nav = FakeAppNavigator()
    private val repo get() = services.links as FakeLinkRepository

    private fun show(links: List<com.stashista.core.model.LinkItem> = sampleProducts) {
        runBlocking { repo.update { links } }
        rule.setContent {
            StashistaTheme { androidx.compose.runtime.CompositionLocalProvider(LocalAppServices provides services) { ProductsScreen(services, nav) } }
        }
        rule.waitForIdle()
        // The view is built on Dispatchers.Default and starts empty, so wait for the first product to show.
        links.firstOrNull { !it.isOrder }?.let { first -> rule.waitUntil(5_000) { !gone(first.title) } }
    }

    private fun card(title: String) = hasContentDescription(title, substring = true)
    private fun gone(title: String) = rule.onAllNodes(card(title)).fetchSemanticsNodes().isEmpty()

    @Test fun showsProductsAsCardsWithPrices_f06() {
        show()
        rule.onNode(card("Steel pressure cooker")).assertIsDisplayed()
        rule.onNodeWithText("6 products").assertIsDisplayed()
    }

    @Test fun orderedProductsAreNotListed_f06() {
        show(sampleProducts + product(9, "Already ordered kettle", "₹700").copy(isOrder = true, orderedAt = 5))
        assertTrue(gone("Already ordered kettle"))
    }

    @Test fun searchWaitsThenFiltersByTitle_f09() {
        show()
        rule.onNodeWithText("Search products").performTextInput("lamp")
        rule.waitUntil(3_000) { gone("Cast iron pan") }
        rule.onNode(card("Desk lamp")).assertIsDisplayed()
    }

    @Test fun soldOutFilter_f08() {
        show()
        rule.onNodeWithContentDescription("Stock, All items").performClick()
        rule.onNode(hasText("Sold out") and hasAnyAncestor(isPopup())).performClick()
        rule.waitUntil(3_000) { gone("Cast iron pan") }
        rule.onNode(card("Linen shirt")).assertIsDisplayed()
    }

    @Test fun raisingTheLowHandleHidesCheaperUnknownAndOtherCurrency_f12() {
        show()
        rule.onNodeWithText("Price").performClick()
        rule.onNodeWithText("All, ₹0 – ₹64,990").assertIsDisplayed()
        rule.onNodeWithContentDescription("Lowest price").performSemanticsAction(SemanticsActions.SetProgress) { it(33f) }
        rule.waitUntil(3_000) { gone("Cast iron pan") }
        rule.onNode(card("Noise cancelling headphones")).assertIsDisplayed()
        assertTrue(gone("Desk lamp") && gone("Travel mug"))
        rule.onNodeWithText("1 in other currencies are hidden.").assertIsDisplayed()
        rule.onNodeWithText("Reset").performClick()
        rule.waitUntil(3_000) { !gone("Cast iron pan") }
    }

    @Test fun currencySwitchShowsTheOtherCurrencyAndResets_f12() {
        show()
        rule.onNodeWithText("Price").performClick()
        rule.waitUntil(3_000) { rule.onAllNodesWithContentDescription("Currency, ₹. Tap to switch").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Currency, ₹. Tap to switch").performClick()
        // Filtering runs on Dispatchers.Default, so wait for the switched range instead of reading it at once.
        rule.waitUntil(3_000) { rule.onAllNodesWithText("All, $0 – $20").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("All, $0 – $20").assertIsDisplayed()
        // A full range lists every currency (DESIGN.md section 6), so nothing disappears yet.
        rule.onNode(card("Cast iron pan")).assertIsDisplayed()
        rule.onNode(card("Travel mug")).assertIsDisplayed()
    }

    @Test fun addToCartButtonAddsAndOffersViewCart_f10() {
        show()
        rule.onAllNodes(hasText("Add to cart"))[0].performClick()
        rule.waitUntil(3_000) { repo.all.value.count { it.inCart } == 2 }
        rule.onNodeWithText("View cart").performClick()
        assertTrue("openCart" in nav.calls)
    }

    @Test fun cartButtonShowsTheCount_f10() {
        show()
        rule.waitUntil(3_000) { rule.onAllNodesWithContentDescription("Cart, 1 items").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Cart, 1 items").performClick()
        assertTrue("openCart" in nav.calls)
    }

    @Test fun moreMenuRefreshesMissingPrices_f11() {
        show()
        rule.onNodeWithContentDescription("More options").performClick()
        rule.onNodeWithText("Refresh missing prices").performClick()
        assertEquals(listOf(null), (services.prices as FakePriceService).refreshed)
    }

    @Test fun tapOpensTheProduct() {
        show()
        rule.onNode(card("Cast iron pan")).performClick()
        rule.waitUntil(3_000) { (services.opener as FakeLinkOpener).opened.isNotEmpty() }
        assertEquals("https://shop.example/p/2" to OpenWith.AUTO, (services.opener as FakeLinkOpener).opened.single())
    }

    @Test fun longPressOpensTheMenu_e01() {
        show()
        rule.onNode(card("Cast iron pan")).performTouchInput { longClick() }
        rule.onNodeWithText("Edit title").assertExists()
        rule.onNodeWithText("Remove from cart").assertExists()
    }

    @Test fun selectingSeveralAndDeleting() {
        show()
        rule.onNodeWithContentDescription("More options").performClick()
        rule.onNodeWithText("Select products").performClick()
        rule.onNode(card("Cast iron pan")).performClick()
        rule.onNode(card("Desk lamp")).performClick()
        rule.onNodeWithText("2 selected").assertIsDisplayed()
        rule.onNodeWithContentDescription("Delete").performClick()
        rule.waitForIdle()
        assertEquals(6, repo.all.value.size) // asks first
        rule.onNode(hasText("Delete") and hasAnyAncestor(isDialog())).performClick()
        rule.waitUntil(3_000) { repo.all.value.size == 4 }
    }

    @Test fun emptyExplainsAndOffersAdd_f05() {
        show(emptyList())
        rule.onNodeWithText("No products yet.").assertIsDisplayed()
        rule.onNodeWithText("Add link").performClick()
        rule.onNodeWithText("Link").assertIsDisplayed()
    }

    @Test fun noPricesAtAllSaysSo_f12() {
        show(listOf(product(1, "Desk lamp", null)))
        rule.onNodeWithText("Price").performClick()
        rule.onNodeWithText("No prices yet. Use Refresh missing prices in the menu.").assertIsDisplayed()
    }

    @Test fun errorStaysOnTheTabWithRetry() {
        rule.setContent {
            StashistaTheme {
                ProductsContent(ProductsView(ProductsState(products = Load.Failed(Failure.STORAGE))), null, emptySet(), emptyList(), null, SilentActions, {})
            }
        }
        rule.onNodeWithText("Products could not be loaded.").assertIsDisplayed()
        rule.onNodeWithText("Try again").assertIsDisplayed()
    }
}

