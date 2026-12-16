package com.stashista.feature.settings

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
import com.stashista.core.model.Load
import com.stashista.core.model.PersonalDetails
import com.stashista.core.model.PersonalField
import com.stashista.core.model.ThemeMode
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Light and dark, normal and 2x text, with obviously fake data. Record with
 * `./gradlew :feature:settings:recordRoborazziDebug -Proborazzi.test.verify=false`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-mdpi")
class SettingsScreenshotTest {
    private val state = SettingsState(
        themeMode = ThemeMode.DARK,
        stats = Load.Ready(libraryStats(sampleLinks, sampleFolders, pending = 2)),
    )

    @Test fun settings_light_1x() = shot("settings", false, 1f) { Settings() }
    @Test fun settings_dark_1x() = shot("settings", true, 1f) { Settings() }
    @Test fun settings_light_2x() = shot("settings", false, 2f) { Settings() }
    @Test fun settings_dark_2x() = shot("settings", true, 2f) { Settings() }

    @Test fun personal_light_1x() = shot("personal", false, 1f) { Personal() }
    @Test fun personal_dark_1x() = shot("personal", true, 1f) { Personal() }
    @Test fun personal_light_2x() = shot("personal", false, 2f) { Personal() }
    @Test fun personal_dark_2x() = shot("personal", true, 2f) { Personal() }

    @Composable
    private fun Settings() = SettingsContent(state, null, SilentSettings, {}, {}, {}, {}, {}, {})

    @Composable
    private fun Personal() = PersonalDetailsPage(Load.Ready(PersonalDetails(sampleFields, 1)), null, SilentPersonal, {})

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
                Box(Modifier.width(360.dp).height(720.dp).background(StashistaTheme.colors.background)) { content() }
            }
        }
    }

    private object SilentSettings : SettingsActions {
        override fun setThemeMode(mode: ThemeMode) = Unit
        override fun retry() = Unit
        override fun refreshPrices() = Unit
        override fun recheck() = Unit
        override fun processPending() = Unit
        override fun noticeShown() = Unit
    }

    private object SilentPersonal : PersonalDetailsActions {
        override fun save(field: PersonalField, onSaved: () -> Unit) = Unit
        override fun delete(id: Long) = Unit
        override fun retry() = Unit
        override fun problemShown() = Unit
    }
}
