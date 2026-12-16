package com.stashista.feature.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppSettings
import com.stashista.core.model.Failure
import com.stashista.core.model.Load
import com.stashista.core.model.MainTab
import com.stashista.core.model.Outcome
import com.stashista.core.model.ProcessingState
import com.stashista.core.model.RefreshState
import com.stashista.core.model.ThemeMode
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakeLinkTools
import com.stashista.core.model.fake.FakePriceService
import com.stashista.core.model.fake.FakeSavePipeline
import com.stashista.core.model.fake.FakeSettingsRepository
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
class SettingsScreenTest {
    @get:Rule val rule = createComposeRule()

    private val prices = FakePriceService()
    private val tools = FakeLinkTools()
    private val pipeline = FakeSavePipeline()
    private val settings = FakeSettingsRepository()
    private val services = FakeAppServices(prices = prices, tools = tools, pipeline = pipeline, settings = settings)
    private val nav = FakeAppNavigator()

    private fun show() {
        runBlocking { (services.links as FakeLinkRepository).update { sampleLinks } }
        rule.setContent {
            StashistaTheme { CompositionLocalProvider(LocalAppServices provides services) { SettingsScreen(services, nav) } }
        }
    }

    @Test fun statsShowEachCount() {
        show()
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Links: 6").fetchSemanticsNodes().isNotEmpty() }
        listOf("Products: 2", "Websites: 1", "Social: 2", "In cart: 1", "Orders: 1", "Pending: 0").forEach {
            rule.onNodeWithContentDescription(it).assertExists()
        }
    }

    @Test fun shortcutsOpenTheirPlaces() {
        show()
        rule.onNodeWithText("Cart").performClick()
        rule.onNodeWithText("Orders").performClick()
        rule.onNodeWithText("Manage folders").performClick()
        rule.onNodeWithText("Browser history").performClick()
        rule.onNodeWithText("Open browser").performClick()
        assertEquals(
            listOf("openCart", "openOrders", "openTab(${MainTab.FOLDERS})", "openBrowser(null, true)", "openBrowser(null, false)"),
            nav.calls,
        )
    }

    @Test fun themeChoiceIsSavedAndMarked() {
        show()
        rule.onNodeWithText("System default").assertIsSelected()
        rule.onNodeWithText("Dark").performScrollTo().performClick()
        rule.waitUntil(5_000) { settings.settings.value?.themeMode == ThemeMode.DARK }
        rule.onNodeWithText("Dark").assertIsSelected()
    }

    @Test fun duplicateProtectionIsExplained() {
        show()
        rule.onNodeWithText("Duplicate protection is on").performScrollTo().assertIsDisplayed()
    }

    @Test fun personalDetailsOpensItsPageAndBackReturns() {
        show()
        rule.onNodeWithText("Personal details").performScrollTo().performClick()
        rule.onNodeWithText("No personal details yet").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back to settings").performClick()
        rule.onNodeWithText("Your library").assertIsDisplayed()
    }

    @Test fun priceToolReportsMissingPricesAndStarts() {
        show()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("1 product without a price").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Refresh missing prices").performScrollTo().performClick()
        assertEquals(listOf<Collection<Long>?>(null), prices.refreshed)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Looking up 1 price").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun priceToolShowsProgressWhileRunning() {
        show()
        prices.state.value = RefreshState(running = true, done = 1, total = 4)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Checking 1 of 4 products").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun recheckSaysAllGoodOrHowManyWereFixedOrWhyItFailed() {
        show()
        rule.onNodeWithText("Re-check classification").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("All links are correctly classified").fetchSemanticsNodes().isNotEmpty() }
        tools.result = Outcome.Ok(2)
        rule.waitUntil(8_000) { rule.onAllNodesWithText("All links are correctly classified").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText("Re-check classification").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Fixed 2 links").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun recheckFailureUsesTheSharedWording() {
        tools.result = Outcome.Failed(Failure.STORAGE)
        show()
        rule.onNodeWithText("Re-check classification").performScrollTo().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Re-check failed.", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun processPendingStartsAndSaysWhenBusy() {
        show()
        rule.onNodeWithText("Process pending now").performScrollTo().performClick()
        assertEquals(1, pipeline.processNowCalls)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Nothing pending, queue checked").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun processPendingShowsProgressWhileRunning() {
        show()
        pipeline.state.value = ProcessingState(running = true, current = 2, total = 5)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Saving 2 of 5").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithText(t: String, substring: Boolean = false) =
        onAllNodes(hasText(t, substring = substring))
    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithContentDescription(t: String) =
        onAllNodes(androidx.compose.ui.test.hasContentDescription(t))
}
