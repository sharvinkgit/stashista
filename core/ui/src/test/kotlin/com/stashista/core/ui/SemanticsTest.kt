package com.stashista.core.ui

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Failure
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
