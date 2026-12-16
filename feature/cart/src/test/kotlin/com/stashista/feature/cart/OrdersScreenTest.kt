package com.stashista.feature.cart

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.performTouchInput
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.LinkItem
import com.stashista.core.model.OpenWith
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
class OrdersScreenTest {
    @get:Rule val rule = createComposeRule()

    private val services = FakeAppServices()
    private val nav = FakeAppNavigator()
    private val repo get() = services.links as FakeLinkRepository
    private val opener get() = services.opener as FakeLinkOpener

    private fun show(links: List<LinkItem> = sampleOrders) {
        runBlocking { repo.update { links } }
        rule.setContent { StashistaTheme { CompositionLocalProvider(LocalAppServices provides services) { OrdersScreen(services, nav) } } }
        rule.waitForIdle()
    }

    private fun waitFor(what: () -> Boolean) = rule.waitUntil(3_000, what)
    private fun gone(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()

    @Test fun listsOrdersNewestFirstWithCountAndDate_h05() {
        show()
        rule.onNodeWithText("2 orders").assertIsDisplayed()
        rule.onAllNodesWithText("Ordered", substring = true).assertCountEquals(2)
        val tops = listOf("Travel mug", "Wool scarf").map { rule.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
        assertTrue("Travel mug is newer and comes first", tops[0] < tops[1])
    }

    @Test fun oneOrderSaysOrderInTheSingular_h05() {
        show(sampleOrders.take(1))
        rule.onNodeWithText("1 order").assertIsDisplayed()
    }

    @Test fun openUsesTheOpener_h05() {
        show()
        rule.onAllNodesWithContentDescription("More actions")[0].performClick()
        rule.onNodeWithText("Open").performClick()
        waitFor { opener.opened.isNotEmpty() }
        assertEquals("https://shop.example/p/11" to OpenWith.AUTO, opener.opened.single())
    }

    @Test fun removeFromOrdersPutsTheLinkBackInProducts_h05_h06() {
        show()
        rule.onAllNodesWithContentDescription("More actions")[0].performClick()
        rule.onNodeWithText("Remove from orders").performClick()
        waitFor { !repo.all.value.single { it.id == 11L }.isOrder }
        rule.onNodeWithText("Removed from orders").assertIsDisplayed()
        waitFor { gone("Travel mug") }
        assertEquals(1, repo.all.value.count { it.isOrder })
    }

    @Test fun deleteAsksFirst_h05() {
        show()
        rule.onAllNodesWithContentDescription("More actions")[0].performClick()
        rule.onNodeWithText("Delete").performClick()
        rule.onNodeWithText("Delete link?").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()
        assertEquals(2, repo.all.value.size)
        rule.onAllNodesWithContentDescription("More actions")[0].performClick()
        rule.onNodeWithText("Delete").performClick()
        rule.onNodeWithText("Delete").performClick()
        waitFor { repo.all.value.size == 1 }
        rule.onNodeWithText("Link deleted").assertIsDisplayed()
    }

    @Test fun longPressOpensTheMenu_h05() {
        show()
        rule.onNodeWithText("Wool scarf").performTouchInput { longClick() }
        rule.onNodeWithText("Edit title").assertExists()
        rule.onNodeWithText("Remove from orders").assertExists()
    }

    @Test fun emptyOrdersPointToTheCart_h05() {
        show(emptyList())
        rule.onNodeWithText("No orders yet.").assertIsDisplayed()
        rule.onNodeWithText("Open cart").performClick()
        assertTrue("openCart" in nav.calls)
    }

    @Test fun backGoesBack_h05() {
        show()
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(listOf("back"), nav.calls)
    }

    @Test fun selectingAndRemovingSeveralOrders_h05() {
        show()
        rule.onNodeWithText("Select").performClick()
        rule.onNodeWithText("Travel mug").performClick()
        rule.onNodeWithText("Wool scarf").performClick()
        rule.onNodeWithText("2 selected").assertIsDisplayed()
        rule.onNode(hasContentDescription("Remove from orders")).performClick()
        waitFor { repo.all.value.none { it.isOrder } }
    }
}
