package com.stashista.core.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.StepRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StepRangeSliderTest {
    @get:Rule val rule = createComposeRule()

    // 0, 10, 20 ... 100, 200 ... : plenty of stops, a known maximum.
    private val full = StepRange.of(64990.0)!!
    private val range = mutableStateOf(full)
    private var resets = 0
    private var dones = 0
    private var ticks = 0
    private val currency = mutableStateOf("₹")
    private var currencies = listOf("₹", "$")

    private val counter = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) { ticks++ }
    }

    private fun show(kind: RangeKind = RangeKind.PRICE, start: StepRange = full) {
        range.value = start
        rule.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides counter) {
                StashistaTheme {
                    StepRangePanel(
                        range.value, kind, { range.value = it }, { resets++; range.value = range.value.reset() }, { dones++ },
                        currency = currency.value, currencies = currencies, onCurrency = { currency.value = it },
                    )
                }
            }
        }
    }

    private fun low() = rule.onNodeWithContentDescription("Lowest price")
    private fun high() = rule.onNodeWithContentDescription("Highest price")
    private fun SemanticsNodeInteraction.setStop(stop: Int) =
        performSemanticsAction(SemanticsActions.SetProgress) { it(stop.toFloat()) }
    private fun SemanticsNodeInteraction.action(label: String) {
        val action = fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == label }
        rule.runOnUiThread { action.action() }
        rule.waitForIdle()
    }
    private fun SemanticsNodeInteraction.spoken() = fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    @Test fun opensAtFullRangeWithResetDisabled() {
        show()
        assertTrue(range.value.isFull)
        rule.onNodeWithText("All, ₹0 – ₹64,990").assertExists()
        rule.onNodeWithText("Reset").assertIsNotEnabled()
        rule.onNodeWithText("Done").assertIsEnabled().performClick()
        assertEquals(1, dones)
    }

    @Test fun eachHandleHasANameASpokenValueAndA48dpTarget() {
        show()
        assertEquals("₹0, no limit", low().spoken())
        assertEquals("₹64,990, no limit", high().spoken())
        low().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        high().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        low().setStop(3)
        assertEquals("₹30", low().spoken())
    }

    @Test fun followersUseTheirOwnNamesAndWords() {
        show(RangeKind.FOLLOWERS, StepRange.of(1_240_000.0)!!)
        rule.onNodeWithText("Any number of followers").assertExists()
        rule.onNodeWithContentDescription("Fewest followers").assertExists()
        assertEquals("1,240,000 followers, no limit", rule.onNodeWithContentDescription("Most followers").spoken())
        rule.onNodeWithText("₹", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Reset").assertExists()
    }

    @Test fun movingEnablesResetAndShowsTheRangeAtOnce() {
        show()
        high().setStop(range.value.stops.indexOf(1000.0))
        rule.onNodeWithText("₹0 – ₹1,000").assertExists()
        rule.onNodeWithText("Reset").assertIsEnabled()
    }

    @Test fun handlesCannotCross() {
        show()
        low().setStop(range.value.high + 5)
        assertEquals(range.value.high - 1, range.value.low)
        high().setStop(0)
        assertEquals(range.value.low + 1, range.value.high)
        assertTrue(range.value.low < range.value.high)
    }

    @Test fun upAndDownMoveOneStop() {
        show()
        low().action("Move up one stop")
        assertEquals(1, range.value.low)
        low().action("Move down one stop")
        low().action("Move down one stop")
        assertEquals(0, range.value.low)
        val last = range.value.stops.lastIndex
        high().action("Move down one stop")
        assertEquals(last - 1, range.value.high)
        high().action("Move by five steps down")
        assertEquals(last - 6, range.value.high)
        high().action("Move up one stop")
        high().action("Move by five steps up")
        high().action("Move by five steps up")
        assertEquals(last, range.value.high)
    }

    @Test fun resetActionAndButtonGoBackToFullRange() {
        show()
        low().setStop(4)
        low().action("Reset")
        assertTrue(range.value.isFull)
        high().setStop(4)
        rule.onNodeWithText("Reset").performClick()
        assertTrue(range.value.isFull)
        assertEquals(2, resets)
        rule.onNodeWithText("Reset").assertIsNotEnabled()
    }

    @Test fun draggingAHandleMovesIt() {
        show()
        high().performTouchInput { swipe(center, Offset(center.x - 100f, center.y), 200) }
        assertTrue("high at ${range.value.high}", range.value.high < range.value.stops.lastIndex)
        assertTrue(ticks in 1..30)
    }

    @Test fun codeChangesDoNotTick() {
        show()
        range.value = range.value.withLow(5)
        rule.waitForIdle()
        range.value = range.value.reset()
        rule.waitForIdle()
        assertEquals(0, ticks)
    }

    @Test fun currencyButtonSwitchesAndHidesWithOne() {
        show()
        rule.onNodeWithContentDescription("Currency, ₹. Tap to switch").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals("$", currency.value)
    }

    @Test fun oneCurrencyHidesTheButton() {
        currencies = listOf("₹")
        show()
        rule.onNodeWithContentDescription("Currency, ₹. Tap to switch").assertDoesNotExist()
    }

    @Test fun filterRunsOnceAfter150msLabelsAreImmediate() {
        var filtered = emptyList<StepRange>()
        rule.mainClock.autoAdvance = false
        rule.setContent {
            StashistaTheme {
                val state = rememberStepRangeState(full.stops) { filtered = filtered + it }
                StepRangePanel(state.range, RangeKind.PRICE, { state.range = it }, state::reset, {}, currency = "₹")
            }
        }
        rule.mainClock.advanceTimeBy(500)
        assertTrue("no filter call at the start", filtered.isEmpty())
        low().setStop(2)
        rule.mainClock.advanceTimeByFrame()
        low().setStop(4)
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithText("₹40 – ₹64,990").assertExists()
        rule.mainClock.advanceTimeBy(100)
        assertTrue(filtered.isEmpty())
        rule.mainClock.advanceTimeBy(100)
        assertEquals(listOf(4), filtered.map { it.low })
    }
}
