package com.stashista.feature.add

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.ThevaFixed
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.shelf.Shelf
import com.dropbox.differ.SimpleImageComparator
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** At the design's 412 dp: the sheet over a dimmed page, as in pictures 12 to 14. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h917dp-mdpi")
class AddScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test fun emptyLight() = shot("empty_light", false, AddForm())

    @Test fun recognisedLight() = shot("recognised_light", false, recognised)

    @Test fun recognisedDark() = shot("recognised_dark", true, recognised)

    @Test fun savedLight() = shot("saved_light", false, saved, landed)

    @Test fun withReducedMotionTheTickIsThereAtOnce() {
        savedStep(still = true)
        rule.onNodeWithTag("saved-tick").assertIsDisplayed()
        rule.onNodeWithTag("saved-thumbnail").assertDoesNotExist()
    }

    @Test fun undoWorksWhileTheThumbnailFalls() {
        var undone = 0
        savedStep(still = false) { undone++ }
        rule.onNodeWithTag("saved-tick").assertIsNotDisplayed()
        rule.onNodeWithTag("saved-thumbnail").assertExists()
        rule.onNodeWithText("Undo").performClick()
        rule.mainClock.advanceTimeByFrame()
        assertEquals(1, undone)
    }

    private fun savedStep(still: Boolean, undo: () -> Unit = {}) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            StashistaTheme(reduceMotion = still) {
                AddPanel(saved, landed, peeking = false, busy = false, actions = AddActions(undo = undo))
            }
        }
    }

    private val saved = AddForm(done = Done(0, listOf("u"), 1, 0, 0, "", Shelf.VIDEOS))

    private val recognised = AddForm(
        text = "https://www.youtube.com/watch?v=sample-video",
        items = listOf(
            Entry(
                LinkKind.LINK, Shelf.VIDEOS, url = "https://www.youtube.com/watch?v=sample-video",
                name = "Kite making, first lesson", creator = "Sample Maker",
            ),
        ),
        tags = Tags(chosen = listOf("Music", "Learn"), suggested = listOf("Music", "Learn"), common = listOf("Food", "Tips", "Home", "Baking", "Travel")),
    )

    private val landed = LinkItem(
        id = 1, url = "u", canonicalKey = "k", title = "Kite making, first lesson", domain = "youtube.com",
        category = LinkCategory.SOCIAL, folderPath = "Social/YouTube", socialApp = "YouTube", createdAt = 1, updatedAt = 1,
    ) to 91

    private fun shot(name: String, dark: Boolean, form: AddForm, row: Pair<LinkItem, Int>? = null) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            StashistaTheme(darkTheme = dark) {
                Box(Modifier.fillMaxSize().background(StashistaTheme.colors.background)) {
                    Box(Modifier.fillMaxSize().background(ThevaFixed.scrim))
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .background(StashistaTheme.colors.background, StashistaTheme.shapes.sheet),
                    ) { AddPanel(form, row, peeking = false, busy = false, actions = AddActions()) }
                }
            }
        }
        rule.mainClock.advanceTimeBy(2_000)
        rule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/add_$name.png",
            roborazziOptions = RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(
                    changeThreshold = 0.001f,
                    imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
                ),
            ),
        )
    }
}
