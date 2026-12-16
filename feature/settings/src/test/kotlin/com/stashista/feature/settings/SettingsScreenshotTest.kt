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
import org.junit.Before
import org.junit.Test
import java.util.Locale
import java.util.TimeZone
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiKeyInfo
import com.stashista.core.model.AiSettingsState
import com.stashista.core.model.AppSettings
import com.stashista.core.model.KeyState
import com.stashista.core.model.KeyTest
import com.stashista.core.model.ModelList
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

    @Test fun ai_light_1x() = shot("ai", false, 1f) { Ai(keys) }
    @Test fun ai_dark_1x() = shot("ai", true, 1f) { Ai(keys) }
    @Test fun ai_light_2x() = shot("ai", false, 2f) { Ai(keys) }
    @Test fun ai_dark_2x() = shot("ai", true, 2f) { Ai(keys) }
    @Config(qualifiers = "w360dp-h1500dp-mdpi")
    @Test fun aimodels_light_1x() = shot("aimodels", false, 1f, 1500) { Ai(emptyList(), open = true) }
    @Config(qualifiers = "w360dp-h1500dp-mdpi")
    @Test fun aimodels_dark_1x() = shot("aimodels", true, 1f, 1500) { Ai(emptyList(), open = true) }

    @Before fun pinTimeAndLanguage() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC")) // the "resting until" time is drawn in the phone's zone
        Locale.setDefault(Locale.US)
    }

    private val keys = listOf(
        AiKeyInfo(1, "groq", "Main", "6789", true, KeyState.OK, null),
        AiKeyInfo(2, "groq", "Spare", "1111", true, KeyState.OK, 1_800_000_000_000L),
        AiKeyInfo(3, "groq", "Old", "2222", true, KeyState.NOT_WORKING, null),
        AiKeyInfo(4, "groq", "Lost", "3333", false, KeyState.UNREADABLE, null),
    )

    @Composable
    private fun Ai(list: List<AiKeyInfo>, open: Boolean = false) {
        val state = AiSettingsState(
            settings = AppSettings(aiOn = true, aiModels = mapOf(AiJob.SORT to "llama-3.1-8b-instant")),
            keys = list, usedToday = 12,
            models = ModelList(listOf("llama-3.1-8b-instant", "llama-3.3-70b-versatile"), 1_790_000_000_000L),
            modelsOpen = open, testResult = KeyTest.Works("llama-3.1-8b-instant", "OK"),
        )
        AiSettingsContent(AiSettingsUi(state, testedKey = 1), now = 1_790_000_000_000L, notice = null, actions = SilentAi, onBack = {})
    }

    @Composable
    private fun Settings() = SettingsContent(state, null, SilentSettings, {}, {}, {}, {}, {}, {})

    @Composable
    private fun Personal() = PersonalDetailsPage(Load.Ready(PersonalDetails(sampleFields, 1)), null, SilentPersonal, {})

    private fun shot(name: String, dark: Boolean, scale: Float, height: Int = 720, content: @Composable () -> Unit) = captureRoboImage(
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
                Box(Modifier.width(360.dp).height(height.dp).background(StashistaTheme.colors.background)) { content() }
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

    private object SilentAi : AiSettingsActions {
        override fun setAiOn(on: Boolean) = Unit
        override fun setAutoSort(on: Boolean) = Unit
        override fun setSortReels(on: Boolean) = Unit
        override fun addKey(nickname: String, secret: String, defaultName: (Int) -> String, onAdded: () -> Unit) = Unit
        override fun testSecret(secret: String) = Unit
        override fun setKeyEnabled(id: Long, enabled: Boolean) = Unit
        override fun move(id: Long, up: Boolean) = Unit
        override fun askDelete(id: Long?) = Unit
        override fun delete(id: Long) = Unit
        override fun testKey(id: Long) = Unit
        override fun toggleModels() = Unit
        override fun refreshModels(secret: String?) = Unit
        override fun setModel(job: AiJob, model: String?) = Unit
        override fun noticeShown() = Unit
    }

    private object SilentPersonal : PersonalDetailsActions {
        override fun save(field: PersonalField, onSaved: () -> Unit) = Unit
        override fun delete(id: Long) = Unit
        override fun retry() = Unit
        override fun problemShown() = Unit
    }
}
