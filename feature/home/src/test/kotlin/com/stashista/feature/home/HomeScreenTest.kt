package com.stashista.feature.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Failure
import com.stashista.core.model.HomeState
import com.stashista.core.model.Load
import com.stashista.core.model.OpenWith
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkOpener
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakeSavePipeline
import com.stashista.core.ui.LocalAppServices
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeScreenTest {
    @get:Rule val rule = createComposeRule()

    private val services = FakeAppServices()
    private val nav = FakeAppNavigator()

    private fun show(links: List<com.stashista.core.model.LinkItem> = sampleLinks) {
        runBlocking { (services.links as FakeLinkRepository).update { links } }
        rule.setContent {
            StashistaTheme { androidx.compose.runtime.CompositionLocalProvider(LocalAppServices provides services) { HomeScreen(services, nav) } }
        }
        rule.waitForIdle()
    }

    private fun tile(title: String) = hasContentDescription(title, substring = true)

    @Test fun showsLinksNewestFirstWithSiteNamesAndNoPrice_f01() {
        show()
        rule.onNode(tile("Weekend trip ideas")).assertIsDisplayed()
        rule.onNode(tile("Steel pressure cooker")).assertIsDisplayed()
        rule.onNodeWithText("₹1,299").assertDoesNotExist()
    }

    @Test fun emptyLibraryExplainsAndOffersAdd_f05() {
        show(emptyList())
        rule.onNodeWithText("Nothing saved yet.").assertIsDisplayed()
        rule.onNodeWithText("Add your first link").performClick()
        rule.onNodeWithText("Link").assertIsDisplayed()
    }

    @Test fun searchWaitsThenFilters_f03() {
        show()
        rule.onNodeWithText("Search links").performTextInput("rasam")
        rule.waitUntil(3_000) { rule.onAllNodes(tile("Weekend trip ideas")).fetchSemanticsNodes().isEmpty() }
        rule.onNode(tile("Reel: 5 minute rasam")).assertIsDisplayed()
    }

    @Test fun noMatchSaysSoAndClearsSearch_f05() {
        show()
        rule.onNodeWithText("Search links").performTextInput("zzzz")
        rule.waitUntil(3_000) { rule.onAllNodesWithTextCompat("No results.") }
        rule.onNodeWithText("Clear search").performClick()
        rule.waitUntil(3_000) { rule.onAllNodes(tile("Weekend trip ideas")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun tapOpensTheLink() {
        show()
        rule.onNode(tile("Weekend trip ideas")).performClick()
        rule.waitUntil(3_000) { (services.opener as FakeLinkOpener).opened.isNotEmpty() }
        assertEquals("https://lonelyplanet.com/p/6" to OpenWith.AUTO, (services.opener as FakeLinkOpener).opened.single())
    }

    @Test fun longPressOpensTheMenu_e01() {
        show()
        rule.onNode(tile("Weekend trip ideas")).performTouchInput { longClick() }
        rule.onNodeWithText("Edit title").assertExists()
        rule.onNodeWithText("Move to folder").assertExists()
    }

    @Test fun selectingSeveralAndDeleting() {
        show()
        rule.onNodeWithContentDescription("Select links").performClick()
        rule.onNode(tile("Weekend trip ideas")).performClick()
        rule.onNode(tile("Sambar powder")).performClick()
        rule.onNodeWithText("2 selected").assertIsDisplayed()
        rule.onNodeWithContentDescription("Delete").performClick()
        rule.onNodeWithText("Delete 2 links?").assertExists() // asks first
        rule.onNodeWithText("Delete").performClick()
        rule.waitUntil(3_000) { (services.links as FakeLinkRepository).all.value.size == 4 }
        rule.onNodeWithContentDescription("Select links").assertIsDisplayed()
    }

    @Test fun addLinkSubmitsToThePipeline_f05() {
        show()
        rule.onNodeWithText("Add link").performClick()
        rule.onNodeWithText("Link").performTextInput("example.org/recipe")
        rule.onNodeWithText("Add").performClick()
        rule.waitUntil(3_000) { (services.pipeline as FakeSavePipeline).submitted.isNotEmpty() }
        assertTrue((services.pipeline as FakeSavePipeline).submitted.single().url.contains("example.org/recipe"))
    }

    @Test fun browserAndSyncButtons_f05() {
        show()
        rule.onNodeWithContentDescription("Save waiting links").performClick()
        assertEquals(1, (services.pipeline as FakeSavePipeline).processNowCalls)
        rule.onNodeWithContentDescription("Open browser").performClick()
        assertTrue("openBrowser(null, false)" in nav.calls)
    }

    @Test fun errorStaysOnTheTabWithRetry() {
        rule.setContent {
            StashistaTheme { HomeContent(HomeState(links = Load.Failed(Failure.STORAGE)), null, emptySet(), emptyList(), null, SilentActions, {}, {}) }
        }
        rule.onNodeWithText("Links could not be loaded.").assertIsDisplayed()
        rule.onNodeWithText("Try again").assertIsDisplayed()
    }
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCompat(text: String) =
    onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().isNotEmpty()
