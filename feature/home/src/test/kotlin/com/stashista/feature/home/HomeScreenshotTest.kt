package com.stashista.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.stashista.core.model.HomeState
import com.stashista.core.model.LinkSort
import com.stashista.core.model.Load
import com.stashista.core.model.ProcessingState
import com.stashista.core.model.SelectionState
import com.stashista.core.model.SourceAbility
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Light and dark, normal and 2x text. Record with
 * `./gradlew :feature:home:recordRoborazziDebug -Proborazzi.test.verify=false`. Same tolerance as :core:ui.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-mdpi")
class HomeScreenshotTest {
    private val ready = HomeState(
        links = Load.Ready(sampleLinks.sortedByDescending { it.createdAt }),
        totalLinks = sampleLinks.size, sort = LinkSort.NEWEST, menu = homeMenu(sampleLinks, KEY_ALL), waiting = 2,
    )
    private val empty = HomeState(links = Load.Ready(emptyList()), menu = homeMenu(emptyList(), KEY_ALL))
    private val selecting = ready.copy(menu = homeMenu(sampleLinks, "folder:Cooking"), links = Load.Ready(sampleLinks.filter { it.folderPath.startsWith("Cooking") }))

    @Test fun home_light_1x() = shot("home", false, 1f) { Screen(ready) }
    @Test fun home_dark_1x() = shot("home", true, 1f) { Screen(ready) }
    @Test fun home_light_2x() = shot("home", false, 2f) { Screen(ready) }
    @Test fun home_dark_2x() = shot("home", true, 2f) { Screen(ready) }

    @Test fun empty_light_1x() = shot("empty", false, 1f) { Screen(empty) }
    @Test fun empty_dark_1x() = shot("empty", true, 1f) { Screen(empty) }
    @Test fun empty_light_2x() = shot("empty", false, 2f) { Screen(empty) }
    @Test fun empty_dark_2x() = shot("empty", true, 2f) { Screen(empty) }

    @Test fun selecting_light_1x() = shot("selecting", false, 1f) { Screen(selecting, SelectionState(setOf(4L))) }
    @Test fun selecting_dark_1x() = shot("selecting", true, 1f) { Screen(selecting, SelectionState(setOf(4L))) }
    @Test fun selecting_light_2x() = shot("selecting", false, 2f) { Screen(selecting, SelectionState(setOf(4L))) }
    @Test fun selecting_dark_2x() = shot("selecting", true, 2f) { Screen(selecting, SelectionState(setOf(4L))) }

    @Composable
    private fun Screen(state: HomeState, selection: SelectionState? = null) {
        val busy = state.copy(processing = ProcessingState(running = state.waiting > 0 && selection == null, current = 1, total = 2))
        HomeContent(busy, selection, SourceAbility.entries.toSet(), emptyList(), null, SilentActions, {}, {})
    }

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
}
