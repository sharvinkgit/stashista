package com.stashista.core.ui.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import com.stashista.core.model.MyProfile
import com.stashista.core.model.PrivacyWarning
import com.stashista.core.ui.sampleLink
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The sheets' content (a sheet window is not captured) in light and dark, at normal and 200% text. No times are shown. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h3000dp-mdpi")
class ShareScreenshotTest {
    @Test fun share_light_1x() = shot("share", false, 1f) { Share() }
    @Test fun share_dark_1x() = shot("share", true, 1f) { Share() }
    @Test fun share_light_2x() = shot("share", false, 2f) { Share() }
    @Test fun share_dark_2x() = shot("share", true, 2f) { Share() }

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
                Box(Modifier.width(360.dp).background(StashistaTheme.colors.surface).padding(Spacing.screenEdge)) { content() }
            }
        }
    }
}

private val link = sampleLink(1, "Idli that stays soft until evening")

@Composable
private fun Share() {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxl)) {
        ShareLinkContent(link, true, null, true, false, {}, {})
        ShareLinkContent(link, true, PrivacyWarning.SECRET_IN_URL, true, true, {}, {})
        ShareLinkContent(link, false, null, false, false, {}, {})
        AddToProfileContent(listOf(MyProfile(1, "Cooking", "", null, 12), MyProfile(2, "Travel", "", null, 1)), null, {}, {}, {})
        AddToProfileContent(emptyList(), null, {}, {}, {})
    }
}
