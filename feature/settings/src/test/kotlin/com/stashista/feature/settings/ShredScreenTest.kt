package com.stashista.feature.settings

import android.app.KeyguardManager
import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.ShredPart
import com.stashista.core.model.ShredResult
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeShredService
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** At 360 dp and the biggest text. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h1800dp-mdpi")
class ShredScreenTest {
    @get:Rule val rule = createComposeRule()

    private val shred = FakeShredService()

    private fun show() = rule.setContent {
        StashistaTheme(darkTheme = false, textScale = 1.36f) {
            ScaledText { SettingsScreen(FakeAppServices(shred = shred), FakeAppNavigator()) }
        }
    }

    private fun tap(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()
    private fun hold(ms: Long) {
        rule.onNodeWithText("Hold for 5 seconds", substring = true).performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(ms)
        rule.mainClock.advanceTimeByFrame()
        rule.onRoot().performTouchInput { up() } // on the root: after a full hold the button is gone
        rule.waitForIdle()
    }
    private fun typeWord() = rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("delete")

    @Test fun choosingPartsNeedsTheWordAndAFullHold() {
        shred.result = ShredResult.Incomplete(setOf(ShredPart.HISTORY))
        show()
        tap("Choose what to delete")
        tap("Browser history")
        hold(6_000) // the word is not typed yet
        assertEquals(0, shred.shredded.size)
        typeWord()
        hold(3_000) // let go early
        assertEquals(0, shred.shredded.size)
        rule.onRoot().captureRoboImage(
            "src/test/screenshots/delete_parts_large.png",
            roborazziOptions = RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(
                    changeThreshold = 0.001f,
                    imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
                ),
            ),
        )
        hold(6_000)
        assertEquals(listOf(setOf(ShredPart.HISTORY)), shred.shredded)
        shred.result = ShredResult.Done
        tap("Try again")
        rule.onNodeWithText("Deleted.").assertExists()
        assertEquals(2, shred.shredded.size)
    }

    @Test fun everythingCanBeStartedFromTalkBackAndClosesTheApp() {
        show()
        tap("Delete everything")
        rule.onNodeWithText("The app will close", substring = true).assertExists()
        typeWord()
        rule.onNodeWithText("Hold for 5 seconds", substring = true).performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(6_000)
        rule.onNodeWithText("The app will close in a moment", substring = true).assertExists()
        assertEquals(listOf(ShredPart.entries.toSet()), shred.shredded)
    }

    @Test fun withAScreenLockThePinIsAskedAndNothingIsDeletedWithoutIt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        show()
        tap("Delete everything")
        rule.onNodeWithText("Delete").assertIsNotEnabled()
        rule.onNodeWithText("Hold for 5 seconds", substring = true).assertDoesNotExist()
        typeWord()
        tap("Delete") // opens the system's PIN screen, which never answers here
        assertEquals(0, shred.shredded.size)
    }
}
