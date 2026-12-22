package com.stashista.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.ui.filter.RangeSheetContent
import com.stashista.core.model.Failure
import com.stashista.core.model.StepRange
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Light and dark, normal and 2x text, 1 px per dp. Record with
 * `./gradlew :core:ui:recordRoborazziDebug -Proborazzi.test.verify=false`. Same tolerance as the theme gallery:
 * text may differ a little between Windows and Linux.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h3000dp-mdpi")
class ComponentsScreenshotTest {

    @Test fun states_light_1x() = shot("states", false, 1f) { States(1f) }
    @Test fun states_dark_1x() = shot("states", true, 1f) { States(1f) }
    @Test fun states_light_2x() = shot("states", false, 2f) { States(2f) }
    @Test fun states_dark_2x() = shot("states", true, 2f) { States(2f) }

    @Test fun slider_light_1x() = shot("slider", false, 1f) { Sliders() }
    @Test fun slider_dark_1x() = shot("slider", true, 1f) { Sliders() }
    @Test fun slider_light_2x() = shot("slider", false, 2f) { Sliders() }
    @Test fun slider_dark_2x() = shot("slider", true, 2f) { Sliders() }

    private fun shot(name: String, dark: Boolean, scale: Float, content: @Composable () -> Unit) = captureRoboImage(
        filePath = "src/test/screenshots/${name}_${if (dark) "dark" else "light"}_${scale.toInt()}x.png",
        roborazziOptions = RoborazziOptions(
            compareOptions = RoborazziOptions.CompareOptions(
                changeThreshold = 0.001f,
                imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
            ),
        ),
    ) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = scale)) {
            StashistaTheme(darkTheme = dark) {
                Box(Modifier.width(360.dp).background(StashistaTheme.colors.background).padding(Spacing.screenEdge)) { content() }
            }
        }
    }
}

@Composable
private fun States(scale: Float) {
    val h = (260 * scale).dp
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
        Box(Modifier.height(h)) { LoadingBlocks(delayMillis = 0) }
        Box(Modifier.height(h)) {
            EmptyState("Nothing saved yet.", "In any app, tap Share and pick Stashista. The link lands here, already sorted.", actionLabel = "Add your first link")
        }
        Box(Modifier.height(h)) { ErrorState("Links could not be loaded.", Failure.STORAGE, {}) }
    }
}

@Composable
private fun Sliders() {
    val stops = StepRange.of(64990.0)!!
    val followers = StepRange.of(1_240_000.0)!!
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
        // Full range, two currencies.
        RangeSheetContent(stops, RangeKind.PRICE, {}, {}, {}, currency = "₹", currencies = listOf("₹", "$"))
        // Moved: Reset is on. The two labels crowd each other and keep their distance.
        RangeSheetContent(stops.withLow(12).withHigh(14), RangeKind.PRICE, {}, {}, {}, currency = "₹")
        // Followers, handle at the very end: the label stays inside the panel.
        RangeSheetContent(followers.withLow(followers.stops.lastIndex - 1), RangeKind.FOLLOWERS, {}, {}, {})
    }
}
