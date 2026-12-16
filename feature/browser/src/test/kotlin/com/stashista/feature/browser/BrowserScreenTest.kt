package com.stashista.feature.browser

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.SaveSource
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeSavePipeline
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The browser around its WebView (PARITY K01, K03, K04, K10). The page itself needs a phone. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h2400dp")
class BrowserScreenTest {
    @get:Rule val rule = createComposeRule()

    private val services = FakeAppServices()
    private val nav = FakeAppNavigator()

    private fun show(url: String? = null) {
        rule.setContent { StashistaTheme { BrowserScreen(services, nav, url) } }
        rule.waitForIdle()
    }

    @Test fun withoutAnAddressTheStartPageShows_andPageActionsWait_k04() {
        show()
        rule.onNodeWithText("Stashista browser").assertIsDisplayed()
        rule.onNodeWithText("New tab").assertIsDisplayed()
        rule.onNodeWithContentDescription("Save to Stashista").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Back").assertIsNotEnabled()
        rule.onNodeWithContentDescription("History").assertIsEnabled()
    }

    @Test fun recentPagesAndSeeAllOpenHistory_k04() {
        services.history.let { kotlinx.coroutines.runBlocking { it.record("https://shop.example/a", "Steel cooker") } }
        show()
        rule.onNodeWithText("Steel cooker").assertIsDisplayed()
        rule.onNodeWithText("See all").performClick()
        rule.onNodeWithText("Today").assertIsDisplayed()
    }

    @Test fun aSafeAddressOpensWithItsHostAndLock_k03() {
        show("https://shop.example/cooker")
        rule.onNodeWithContentDescription("Secure connection").assertIsDisplayed()
        rule.onNodeWithText("shop.example").assertIsDisplayed()
        rule.onNodeWithText("Fill", useUnmergedTree = true).assertExists()
    }

    @Test fun anUnsafeStartAddressShowsTheStartPageInstead() {
        show("javascript:alert(1)")
        rule.onNodeWithText("Stashista browser").assertIsDisplayed()
    }

    @Test fun saveUsesTheNormalPipeline_k10() {
        show("https://shop.example/cooker")
        rule.onNodeWithContentDescription("Save to Stashista").performClick()
        rule.waitForIdle()
        val request = (services.pipeline as FakeSavePipeline).submitted.single()
        assertEquals("https://shop.example/cooker", request.url)
        assertEquals(SaveSource.BROWSER, request.source)
        rule.onNodeWithText("Saved. It will be sorted shortly.", useUnmergedTree = true).assertExists()
    }

    @Test fun theMenuHasEveryV12Action_k01() {
        show("https://shop.example/cooker")
        rule.onNodeWithContentDescription("More options").performClick()
        listOf("Save to Stashista", "Fill form", "Open in external browser", "Share", "Copy link", "History", "Clear history").forEach {
            rule.onNode(hasText(it) and hasAnyAncestor(isPopup())).assertIsDisplayed()
        }
        rule.onNode(hasText("Open in external browser") and hasAnyAncestor(isPopup())).performClick()
        rule.waitForIdle()
        assertEquals("https://shop.example/cooker", (services.opener as com.stashista.core.model.fake.FakeLinkOpener).opened.single().first)
    }

    @Test fun closeLeavesTheBrowser_k01() {
        show()
        rule.onNodeWithContentDescription("Close browser").performClick()
        assertEquals(listOf("back"), nav.calls)
    }

    @Test fun thePreviewShowsTheRealHostAndWhatGoesWhere_andEveryRowCanBeUnticked_k12() {
        val ticks = mutableListOf<Pair<Int, Boolean>>()
        var filled = 0
        var preview by mutableStateOf(
            FillPreview(
                "xn--pple-43d.com", "https://xn--pple-43d.com", "https://xn--pple-43d.com/", "https://xn--pple-43d.com/", 1,
                listOf(FillItem(0, "s", "E-mail address", "Email", "asha.rao@example.in"), FillItem(1, "s", "Mobile", "Phone", "+91 98765 43210")),
            ),
        )
        rule.setContent {
            StashistaTheme {
                FillPreviewDialog(preview, { i, t -> ticks += i to t; preview = preview.copy(items = preview.items.map { if (it.index == i) it.copy(ticked = t) else it }) }, { filled++ }, {})
            }
        }
        rule.onNodeWithText("Fill on xn--pple-43d.com?").assertIsDisplayed()
        rule.onNodeWithText("asha.rao@example.in").assertIsDisplayed()
        rule.onNodeWithText("On the page: E-mail address").assertIsDisplayed()
        rule.onNodeWithText("Email").performClick()
        rule.onNodeWithText("Phone").performClick()
        assertEquals(listOf(0 to false, 1 to false), ticks)
        rule.onNode(hasText("Fill") and hasClickAction()).assertIsNotEnabled()
        rule.onNodeWithText("Phone").performClick()
        rule.onNode(hasText("Fill") and hasClickAction()).performClick()
        assertEquals(1, filled)
    }
}
