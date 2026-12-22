package com.stashista.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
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
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.FolderNode
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderTree
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Same settings as [ActionsScreenshotTest]. Record with `./gradlew :core:ui:recordRoborazziDebug -Proborazzi.test.verify=false`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h900dp-mdpi")
class FolderScreenshotTest {
    @Test fun folders_light_1x() = shot("folders", false, 1f) { Browser() }
    @Test fun folders_dark_1x() = shot("folders", true, 1f) { Browser() }
    @Test fun folders_light_2x() = shot("folders", false, 2f) { Browser() }
    @Test fun folders_dark_2x() = shot("folders", true, 2f) { Browser() }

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
                Box(Modifier.width(360.dp).height(if (scale > 1f) 1500.dp else 760.dp).background(StashistaTheme.colors.background)) { content() }
            }
        }
    }
}

private fun node(path: String, total: Int, origin: FolderOrigin = FolderOrigin.AUTO, platform: String? = null, creators: Int = 0) =
    FolderNode(path, origin, total, total, platform, creators)

@Composable
private fun Browser() {
    val tree = FolderTree(
        listOf(
            node("Social", 31, FolderOrigin.DEFAULT), node("Social/Instagram", 12, FolderOrigin.DEFAULT),
            node("Social/Instagram/Users", 0, FolderOrigin.DEFAULT, "instagram", 7), node("Social/YouTube", 4, FolderOrigin.DEFAULT),
            node("Shopping", 8, FolderOrigin.DEFAULT), node("Shopping/Products", 8, FolderOrigin.DEFAULT),
            node("Websites", 3, FolderOrigin.DEFAULT),
            node("Cooking", 9, FolderOrigin.USER), node("Cooking/South Indian", 5), node("Garden", 0, FolderOrigin.USER),
        ),
        linkCount = 52,
    )
    FolderBrowserContent(
        tree, setOf("Social"), "", false, true, {}, {}, {}, {}, {}, {}, { _, _ -> }, {},
    )
}
