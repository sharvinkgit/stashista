package com.stashista.core.ui

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.CategoryMenu
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SelectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SemanticsTest {
    @get:Rule val rule = createComposeRule()

    private val product = sampleLink(1, "Pressure cooker", "https://www.amazon.in/dp/1", "amazon.in", LinkCategory.PRODUCT, "Shopping")

    @Test fun tileSpeaksTitleSiteAndVideo() {
        val reel = sampleLink(1, "Rasam", "https://www.instagram.com/reel/x/")
        rule.setContent { StashistaTheme { LinkTile(reel, {}) } }
        rule.onNodeWithContentDescription("Rasam, Instagram, video").assertHeightIsAtLeast(48.dp)
    }

    @Test fun folderTileHasNoSiteName() {
        rule.setContent { StashistaTheme { FolderLinkTile(sampleLink(1, "Rasam"), {}) } }
        rule.onNodeWithContentDescription("Rasam").assertExists()
    }

    @Test fun tileNeverShowsAPrice() {
        rule.setContent { StashistaTheme { LinkTile(product.copy(price = "₹99"), {}) } }
        rule.onNodeWithText("₹99").assertDoesNotExist()
    }

    @Test fun approximatePriceIsSpokenAsAbout() {
        rule.setContent { StashistaTheme { ProductCard(product.copy(price = "₹1,299", priceApprox = true), {}, {}) } }
        rule.onNodeWithContentDescription("Pressure cooker, about ₹1,299, Amazon").assertExists()
    }

    @Test fun missingPriceSaysSo() {
        rule.setContent { StashistaTheme { ProductCard(product, {}, {}) } }
        rule.onNodeWithText("Price not found").assertExists()
    }

    @Test fun cartButtonIsBig() {
        var clicks = 0
        rule.setContent { StashistaTheme { ProductCard(product, {}, { clicks++ }, Modifier.width(158.dp)) } }
        rule.onNodeWithText("Add to cart").assertHeightIsAtLeast(48.dp).assertIsEnabled().performClick()
        assertEquals(1, clicks)
    }

    @Test fun orderedIsDisabled() {
        rule.setContent { StashistaTheme { ProductCard(product.copy(isOrder = true), {}, {}) } }
        rule.onNodeWithText("Ordered").assertIsNotEnabled()
    }

    @Test fun listButtonIsSpokenWithTheCurrentList() {
        rule.setContent { StashistaTheme { CategoryButton(sampleMenu(), {}) } }
        rule.onNodeWithContentDescription("Choose a list, Instagram selected").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
    }

    @Test fun defaultListIsAllLinks() {
        rule.setContent { StashistaTheme { CategoryButton(CategoryMenu(emptyList()), {}) } }
        rule.onNodeWithContentDescription("Choose a list, All links selected").assertExists()
    }

    @Test fun menuHidesEmptyListsAndGroupsTheRest() {
        rule.setContent { StashistaTheme { CategoryMenuContent(sampleMenu()) {} } }
        rule.onNodeWithText("X").assertDoesNotExist()
        rule.onNodeWithText("Social apps").assertExists()
        rule.onNodeWithText("Folders").assertExists()
        rule.onNodeWithText("12").assertExists()
    }

    @Test fun clearButtonAppearsWithTextAndClears() {
        var text = "rasam"
        rule.setContent { StashistaTheme { SearchField(text, { text = it }, "Search links") } }
        rule.onNodeWithContentDescription("Clear search").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals("", text)
    }

    @Test fun errorStateRetries() {
        var tries = 0
        rule.setContent { StashistaTheme { ErrorState("Links could not be loaded.", Failure.STORAGE, { tries++ }) } }
        rule.onNodeWithText("Try again").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, tries)
    }

    @Test fun everyFailureHasWordsWithoutExclamation() {
        Failure.entries.forEach {
            val t = org.robolectric.RuntimeEnvironment.getApplication().getString(failureRes(it))
            assertTrue(it.name, t.isNotBlank())
            assertFalse(it.name, "!" in t)
        }
    }

    @Test fun selectionTapsAndToggles() {
        var state = SelectionState()
        var opened = 0
        state.tap(1, { opened++ }) { state = it }
        assertEquals(1, opened)
        state = state.toggle(1)
        state.tap(2, { opened++ }) { state = it }
        assertEquals(setOf(1L, 2L), state.selectedIds)
        assertEquals(1, opened)
        state = state.toggle(1).toggle(2)
        assertFalse(state.active)
    }
}
