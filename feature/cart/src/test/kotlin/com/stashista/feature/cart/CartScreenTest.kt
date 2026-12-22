package com.stashista.feature.cart

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkItem
import com.stashista.core.model.OpenWith
import com.stashista.core.model.Outcome
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkOpener
import com.stashista.core.model.fake.FakeLinkRepository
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
class CartScreenTest {
    @get:Rule val rule = createComposeRule()

    private val services = FakeAppServices()
    private val nav = FakeAppNavigator()
    private val repo get() = services.links as FakeLinkRepository
    private val opener get() = services.opener as FakeLinkOpener

    private fun show(links: List<LinkItem> = sampleCart) {
        runBlocking { repo.update { links } }
        rule.setContent { StashistaTheme { CompositionLocalProvider(LocalAppServices provides services) { CartScreen(services, nav) } } }
        rule.waitForIdle()
        // The cart list is built on Dispatchers.Default: wait until it is on screen, not just until Compose is idle.
        links.firstOrNull { it.inCart }?.let { first -> waitFor { !gone(first.title) } }
    }

    private fun waitFor(what: () -> Boolean) = rule.waitUntil(3_000, what)
    private fun gone(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
    private fun inCart() = repo.all.value.filter { it.inCart }.map { it.id }.sorted()

    @Test fun listsTheCartWithPriceAndSoldOutMark_h01() {
        show()
        rule.onNodeWithText("Steel pressure cooker").assertIsDisplayed()
        rule.onNodeWithText("₹1,299").assertIsDisplayed()
        rule.onNodeWithText("Sold out").assertIsDisplayed()
        rule.onNodeWithText("Price n/a").assertIsDisplayed()
        rule.onNodeWithText("4 items").assertIsDisplayed()
    }

    @Test fun showsTheTotalAndHowManyItemsHaveAPrice_h02() {
        show()
        rule.onNodeWithText("₹4,648").assertIsDisplayed()
        rule.onNodeWithText("Estimated · 3 of 4 priced").assertIsDisplayed()
    }

    @Test fun mixedCurrenciesShowNoTotal_h02() {
        show(listOf(product(1, "Pan", "₹100"), product(2, "Mug", "$20")))
        rule.onNodeWithText("Mixed currencies").assertIsDisplayed()
        assertTrue(gone("₹100") .not())
    }

    @Test fun noPriceShowsTotalUnavailable_h02() {
        show(listOf(product(1, "Desk lamp", null)))
        rule.onNodeWithText("Total unavailable").assertIsDisplayed()
    }

    @Test fun removeTakesTheItemOutOfTheCart_h01() {
        show()
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Remove from cart"))[0].performClick()
        waitFor { inCart().size == 3 }
        assertTrue(repo.all.value.none { it.isOrder })
    }

    @Test fun markOrderedMovesOneItemAndOffersTheOrders_h01_h03() {
        show()
        rule.onAllNodesWithText("Mark ordered")[0].performClick()
        rule.onNodeWithText("Moved 1 item to Orders").assertIsDisplayed()
        waitFor { repo.all.value.count { it.isOrder } == 1 }
        rule.onNodeWithText("View").performClick()
        assertTrue("openOrders" in nav.calls)
    }

    @Test fun checkoutAsksFirstAndCancelChangesNothing_h03() {
        show()
        rule.onNodeWithText("Checkout").performClick()
        rule.onNodeWithText("Move 4 items from your cart to Orders? You can undo this from the Orders screen.").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()
        assertEquals(listOf(1L, 2L, 3L, 4L), inCart())
    }

    @Test fun checkoutMovesEverythingToOrders_h03() {
        show()
        rule.onNodeWithText("Checkout").performClick()
        rule.onNodeWithText("Move to Orders").performClick()
        waitFor { repo.all.value.all { it.isOrder } }
        rule.onNodeWithText("Moved 4 items to Orders").assertIsDisplayed()
        rule.onNodeWithText("View").performClick()
        assertTrue("openOrders" in nav.calls)
        assertTrue(inCart().isEmpty())
        rule.onNodeWithText("Your cart is empty.").assertIsDisplayed()
    }

    @Test fun checkoutOffersOneButtonPerShopThatOpensTheShopPage_h04() {
        show()
        rule.onNodeWithText("Checkout").performClick()
        rule.onNodeWithText("Open Other (1 of 2)").performClick()
        waitFor { opener.opened.size == 1 }
        // Nothing moved yet: the purchase happens on the shop first.
        assertEquals(listOf(1L, 2L, 3L, 4L), inCart())
        // Each tap opens the shop's next item.
        rule.onNodeWithText("Open Other (2 of 2)").performClick()
        waitFor { opener.opened.size == 2 }
        assertEquals(setOf("https://other.example/p/2", "https://other.example/p/4"), opener.opened.map { it.first }.toSet())
        assertTrue(opener.opened.all { it.second == OpenWith.AUTO })
    }

    @Test fun anUnsafeShopAddressIsRefusedAndTheReasonShown_h04() {
        opener.result = Outcome.Failed(Failure.INVALID_LINK)
        show(listOf(product(1, "Pan", "₹100")))
        rule.onNodeWithText("Checkout").performClick()
        rule.onNodeWithText("Open Shop").performClick()
        waitFor { opener.opened.size == 1 }
        rule.onNodeWithText(org.robolectric.RuntimeEnvironment.getApplication().getString(com.stashista.core.ui.failureRes(Failure.INVALID_LINK))).assertIsDisplayed()
        assertEquals(listOf(1L), inCart())
    }

    @Test fun tapOpensTheProductAndLongPressOpensTheMenu_h01() {
        show()
        rule.onNodeWithText("Cast iron pan").performClick()
        waitFor { opener.opened.isNotEmpty() }
        assertEquals("https://other.example/p/2", opener.opened.single().first)
        rule.waitForIdle()
        waitFor { !gone("Cast iron pan") }
        rule.onNodeWithText("Cast iron pan").performTouchInput { longClick() }
        rule.onNodeWithText("Edit name and tags").assertExists()
        rule.onNodeWithText("Remove from cart").assertExists()
    }

    @Test fun emptyCartPointsToProducts_h01() {
        show(emptyList())
        rule.onNodeWithText("Your cart is empty.").assertIsDisplayed()
        rule.onNodeWithText("See products").performClick()
        assertTrue("openTab(PRODUCTS)" in nav.calls)
    }

    @Test fun ordersAndBackButtonsNavigate_h01() {
        show()
        rule.onNodeWithText("Orders").performClick()
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(listOf("openOrders", "back"), nav.calls)
    }

    @Test fun selectingAndRemovingAsksFirstAndCanBeUndone_h01() {
        show()
        rule.onNodeWithText("Select").performClick()
        rule.onNodeWithText("Cast iron pan").performClick()
        rule.onNodeWithText("1 selected").assertIsDisplayed()
        rule.onNodeWithText("Remove").performClick()
        rule.onNodeWithText("Remove this?").assertIsDisplayed()
        assertEquals(4, repo.all.value.size)
        rule.onAllNodesWithText("Remove").onLast().performClick()
        waitFor { repo.all.value.size == 3 }
        rule.onNodeWithText("Undo").performClick()
        waitFor { repo.all.value.size == 4 }
    }

    @Test fun theBarMarksTickedItemsOrdered_h01() {
        show()
        rule.onNodeWithText("Select").performClick()
        rule.onNodeWithText("Cast iron pan").performClick()
        rule.onNodeWithText("Mark as ordered").performClick()
        waitFor { repo.all.value.count { it.isOrder } == 1 }
        assertEquals(3, inCart().size)
    }
}
