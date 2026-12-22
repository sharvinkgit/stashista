package com.stashista.core.ui.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.SourceAbility
import com.stashista.core.ui.DialogPanel
import com.stashista.core.ui.sampleLink
import com.stashista.core.ui.shell.SheetPanel
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The three-dot sheet (design picture 04), the remove question, the selection bar and a dialog. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h1600dp-mdpi")
class ItemMenuScreenshotTest {
    @Test fun light() = shot(false)
    @Test fun dark() = shot(true)

    private fun shot(dark: Boolean) = captureRoboImage(
        filePath = "src/test/screenshots/itemmenu_${if (dark) "dark" else "light"}.png",
        roborazziOptions = RoborazziOptions(
            compareOptions = RoborazziOptions.CompareOptions(
                changeThreshold = 0.001f,
                imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
            ),
        ),
    ) {
        val link = sampleLink()
        val library = SourceAbility.entries.toSet() - SourceAbility.REMOVE_FROM_PROFILE - SourceAbility.COPY_OUT
        StashistaTheme(darkTheme = dark) {
            Column(Modifier.width(412.dp).background(StashistaTheme.colors.background), Arrangement.spacedBy(Spacing.l)) {
                SheetPanel(link.title, {}) { OptionPages(link, menuRows(link, library), null, false) {} }
                SheetPanel(link.title, {}) { OptionPages(link, menuRows(link, library), null, true) {} }
                SheetPanel("Remove this?", {}) { RemoveQuestion(listOf(link), {}, {}) }
                SelectionPanel(3, selectionRows(listOf(link), library), false, {}, {}, {})
                DialogPanel("Move to folder", "Move", {}, {}, confirmEnabled = false) {}
            }
        }
    }
}
