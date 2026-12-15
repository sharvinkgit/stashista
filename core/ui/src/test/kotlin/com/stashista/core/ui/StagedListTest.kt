package com.stashista.core.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.LinkItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1600dp-mdpi")
class StagedListTest {
    @get:Rule val rule = createComposeRule()

    private val links = listOf(
        link(-1, "Idli recipe", "Cooking/South Indian"),
        link(-2, "Dosa batter", "Cooking/South Indian"),
        link(-3, "Brownies", "Cooking/Desserts"),
    )

    private var chosen by mutableStateOf(emptySet<Long>())
    private val looked = mutableListOf<LinkItem>()

    private fun show(reduceMotion: Boolean = false) {
        rule.setContent {
            StashistaTheme(reduceMotion = reduceMotion) {
                StagedList(links, chosen, { chosen = it }, root = "Cooking", onLook = { looked += it })
            }
        }
    }

    @Test fun tapTicksAndUnticksAndTheCountFollows() {
        show()
        rule.onNodeWithText("0 of 3 selected").assertExists()
        rule.onNodeWithText("Brownies").performClick()
        rule.onNodeWithText("1 of 3 selected").assertExists()
        rule.onNodeWithText("Brownies").performClick()
        assertEquals(emptySet<Long>(), chosen)
    }

    @Test fun selectAllAndNoneActOnTheShownLinksOnly() {
        show()
        rule.onNodeWithText("Select all").performClick()
        assertEquals(setOf(-1L, -2L, -3L), chosen)
        rule.onNodeWithText("Select none").performClick()
        assertEquals(emptySet<Long>(), chosen)
        rule.onNodeWithContentDescription("Subfolder, All").performClick()
        rule.onNode(hasText("South Indian") and hasAnyAncestor(isPopup())).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Select all").performClick()
        assertEquals(setOf(-1L, -2L), chosen)
    }

    @Test fun longPressAsksTheScreenToLook() {
        show()
        rule.onNodeWithText("Brownies").performTouchInput { longClick() }
        assertEquals(listOf(-3L), looked.map { it.id })
    }

    @Test fun filterChangesTheListWithMotion_d27() {
        show()
        rule.onNodeWithContentDescription("Subfolder, All").performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNode(hasText("Desserts") and hasAnyAncestor(isPopup())).performClick()
        rule.mainClock.advanceTimeBy(60)
        rule.onNodeWithText("Idli recipe").assertExists() // still fading out after 60 ms
        rule.mainClock.advanceTimeBy(600)
        rule.onNodeWithText("Idli recipe").assertDoesNotExist()
        rule.onNodeWithText("Brownies").assertExists()
    }

    @Test fun reducedMotionStillFiltersWithoutTheSlide_d27() {
        show(reduceMotion = true)
        rule.onNodeWithContentDescription("Subfolder, All").performClick()
        rule.onNode(hasText("Desserts") and hasAnyAncestor(isPopup())).performClick()
        rule.waitForIdle() // the 100 ms fade is not timed here: Motion.filter() is fixed by the constants below
        rule.onNodeWithText("Idli recipe").assertDoesNotExist()
        rule.onNodeWithText("Brownies").assertExists()
    }

    @Test fun motionTimesComeFromTheDesignTable_d27() {
        assertEquals(150, com.stashista.core.designsystem.Motion.FILTER_OUT)
        assertEquals(350, com.stashista.core.designsystem.Motion.FILTER_IN)
        assertEquals(100, com.stashista.core.designsystem.Motion.REDUCED_FADE)
    }
}
