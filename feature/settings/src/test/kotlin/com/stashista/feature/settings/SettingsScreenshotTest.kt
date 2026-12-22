package com.stashista.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppSettings
import com.stashista.core.model.Load
import com.stashista.core.model.ThemeMode
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Settings list in light and dark, with made-up numbers. Record with `recordRoborazziDebug`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h920dp-mdpi")
class SettingsScreenshotTest {
    @Test fun settings_light() = shot(false)
    @Test fun settings_dark() = shot(true)

    private fun shot(dark: Boolean) = captureRoboImage(
        filePath = "src/test/screenshots/settings_${if (dark) "dark" else "light"}.png",
        roborazziOptions = RoborazziOptions(
            compareOptions = RoborazziOptions.CompareOptions(
                changeThreshold = 0.001f,
                imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
            ),
        ),
    ) {
        StashistaTheme(darkTheme = dark) {
            Box(Modifier.width(412.dp).height(920.dp).background(StashistaTheme.colors.background)) {
                val state = SettingsState(
                    settings = AppSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT),
                    stats = Load.Ready(LibraryStats(links = 40, videos = 21, shopping = 12, others = 7)),
                )
                SettingsContent(state, null, Silent, {}, {}, {}, {})
            }
        }
    }

    private object Silent : SettingsActions {
        override fun change(edit: (AppSettings) -> AppSettings) = Unit
        override fun retry() = Unit
        override fun refreshPrices() = Unit
        override fun recheck() = Unit
        override fun processPending() = Unit
        override fun noticeShown() = Unit
    }
}
