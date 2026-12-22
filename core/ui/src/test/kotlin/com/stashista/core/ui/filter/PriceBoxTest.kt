package com.stashista.core.ui.filter

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.StashistaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PriceBoxTest {
    @get:Rule val rule = createComposeRule()

    private var stops by mutableStateOf(listOf(86.0, 100.0, 150.0, 200.0, 250.0, 300.0, 310.0))
    private var min by mutableStateOf<Double?>(null)
    private var max by mutableStateOf<Double?>(null)

    private fun show() = rule.setContent {
        StashistaTheme { PriceBox(stops, min, max, { low, high -> min = low; max = high }, currency = "₹") }
    }

    private fun low() = rule.onNodeWithContentDescription("Lowest price")
    private fun high() = rule.onNodeWithContentDescription("Highest price")

    /** The change is reported a moment after the handles stop. */
    private fun settle() {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
    }

    private fun action(handle: String, label: String) {
        val actions = rule.onNodeWithContentDescription(handle).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        rule.runOnUiThread { actions.first { it.label == label }.action() }
        settle()
    }

    @Test fun talkBackMovesOneStopAndTheTouchAreasAre48dp() {
        show()
        low().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        high().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        action("Lowest price", "Move up one stop")
        assertEquals(100.0, min)
        action("Highest price", "Move down one stop")
        assertEquals(300.0, max)
        rule.onNodeWithText("₹100 to ₹300").assertExists()
        action("Lowest price", "Reset")
        assertEquals(null to null, min to max)
    }

    @Test fun handlesNeverCross() {
        show()
        low().performSemanticsAction(SemanticsActions.SetProgress) { it(99f) }
        settle()
        assertEquals(300.0, min)
        high().performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        settle()
        assertEquals(300.0 to null, min to max) // one stop above 300 is the end
    }

    @Test fun letsGoOfAValueThatIsNoLongerAStop() {
        min = 150.0
        max = 310.0
        show()
        settle()
        assertEquals(150.0 to null, min to max)
        stops = listOf(200.0, 250.0, 300.0)
        settle()
        assertEquals(null, min)
    }

    @Test fun hiddenWhenThereIsNothingToChoose() {
        stops = listOf(500.0)
        min = 500.0
        show()
        rule.onNodeWithText("Price").assertDoesNotExist()
        settle()
        assertEquals(null, min)
    }
}
