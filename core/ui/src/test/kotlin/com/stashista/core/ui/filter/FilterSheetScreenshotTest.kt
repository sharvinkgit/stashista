package com.stashista.core.ui.filter

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.shelf.Choice
import com.stashista.core.model.shelf.Facet
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The filter sheet (design picture 10) with the price box above it (picture 09). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h900dp-mdpi")
class FilterSheetScreenshotTest {
    @Test fun light() = shot(false)
    @Test fun dark() = shot(true)

    private fun shot(dark: Boolean) = captureRoboImage(
        filePath = "src/test/screenshots/filtersheet_${if (dark) "dark" else "light"}.png",
        roborazziOptions = RoborazziOptions(
            compareOptions = RoborazziOptions.CompareOptions(
                changeThreshold = 0.001f,
                imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
            ),
        ),
    ) {
        StashistaTheme(darkTheme = dark) {
            Column(
                Modifier.width(412.dp).background(StashistaTheme.colors.background),
                verticalArrangement = Arrangement.spacedBy(Spacing.l),
            ) {
                PriceBox(
                    listOf(80.0) + (2..19).map { it * 50.0 } + (10..19).map { it * 100.0 } + 2_200.0, null, 1_500.0, { _, _ -> },
                    Modifier.padding(Spacing.screenEdge), currency = "₹",
                )
                FilterChoices(
                    Facet.TYPE, listOf(Choice("Decor", 8), Choice("Kitchen", 7), Choice("Saree", 7), Choice("Shoes", 4)),
                    setOf("Decor", "Kitchen"), {}, 15, {},
                )
            }
        }
    }
}
