package com.stashista.feature.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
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

    private fun open(row: String) = rule.onNodeWithText(row).performScrollTo().performClick()

    @Test fun theTreasureCardShowsEveryNumber() {
        show()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("product", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Your treasure").performClick()
        listOf("All saved links: 6", "In cart: 1", "Orders: 1", "Waiting to be read: 0").forEach {
            rule.onNodeWithContentDescription(it).assertExists()
        }
    }

    @Test fun rowsOpenTheirPlaces() {
        show()
        open("Recently removed")
        open("Edit profile")
        assertEquals(listOf("openRemoved", "openProfilePage"), nav.calls)
    }

    @Test fun switchesAndChoicesAreSaved() {
        show()
        open("Dark mode")
        open("Ask before removing")
        open("Items in each row")
        rule.onNodeWithText("2 (bigger pictures)").performClick()
        rule.waitUntil(5_000) { settings.settings.value?.itemsPerRow == 2 }
        val saved = settings.settings.value!!
        assertEquals(ThemeMode.DARK, saved.themeMode)
        assertEquals(false, saved.askBeforeRemoving)
    }

    @Test fun formDetailsOpenAndBackReturns() {
        show()
        open("My details for forms")
        rule.onNodeWithText("No personal details yet").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Your treasure").assertExists()
    }

    @Test fun theKeyPageOpensFromTheVersionWithSevenTapsOrTheTalkBackAction() {
        show()
        open("About")
        val version = rule.onNodeWithText("Version", substring = true)
        repeat(6) { version.performClick() }
        rule.onNodeWithText("1 more tap for the key page").assertExists()
        version.performClick()
        rule.onNodeWithText("AI keys").assertExists()
        rule.onNodeWithContentDescription("Back").performClick() // back to About
        val action = version.fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        assertEquals("Open the key page", action.label)
        rule.runOnUiThread { action.action() }
        rule.onNodeWithText("AI keys").assertExists()
    }

    @Test fun priceToolReportsMissingPricesAndStarts() {
        show()
        open("Tidy up")
        rule.waitUntil(5_000) { rule.onAllNodesWithText("1 product without a price").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Refresh missing prices").performClick()
        assertEquals(listOf<Collection<Long>?>(null), prices.refreshed)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Looking up 1 price").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun priceToolShowsProgressWhileRunning() {
        show()
        open("Tidy up")
        prices.state.value = RefreshState(running = true, done = 1, total = 4)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Checking 1 of 4 products").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun recheckSaysAllGoodOrHowManyWereFixedOrWhyItFailed() {
        show()
        open("Tidy up")
        open("Re-check classification")
        rule.waitUntil(5_000) { rule.onAllNodesWithText("All links are correctly classified").fetchSemanticsNodes().isNotEmpty() }
        tools.result = Outcome.Ok(2)
        rule.waitUntil(8_000) { rule.onAllNodesWithText("All links are correctly classified").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText("Re-check classification").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Fixed 2 links").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun recheckFailureUsesTheSharedWording() {
        tools.result = Outcome.Failed(Failure.STORAGE)
        show()
        open("Tidy up")
        open("Re-check classification")
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Re-check failed.", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun processPendingStartsAndSaysWhenBusy() {
        show()
        open("Tidy up")
        open("Process pending now")
        assertEquals(1, pipeline.processNowCalls)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Nothing pending, queue checked").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun processPendingShowsProgressWhileRunning() {
        show()
        open("Tidy up")
        pipeline.state.value = ProcessingState(running = true, current = 2, total = 5)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Saving 2 of 5").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithText(t: String, substring: Boolean = false) =
        onAllNodes(hasText(t, substring = substring))
    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithContentDescription(t: String) =
        onAllNodes(androidx.compose.ui.test.hasContentDescription(t))
}
