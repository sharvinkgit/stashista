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
import com.stashista.core.model.FolderDeleteImpact
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.ProcessingNotice
import com.stashista.core.model.ProcessingState
import com.stashista.core.model.SelectionState
import com.stashista.core.model.SourceAbility
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Same settings as [ComponentsScreenshotTest]. Dialogs are drawn as panels, because a dialog window is not captured. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h3000dp-mdpi")
class ActionsScreenshotTest {

    @Test fun sheet_light_1x() = shot("sheet", false, 1f) { Sheet() }
    @Test fun sheet_dark_1x() = shot("sheet", true, 1f) { Sheet() }
    @Test fun sheet_light_2x() = shot("sheet", false, 2f) { Sheet() }
    @Test fun sheet_dark_2x() = shot("sheet", true, 2f) { Sheet() }

    @Test fun dialogs_light_1x() = shot("dialogs", false, 1f) { Dialogs() }
    @Test fun dialogs_dark_1x() = shot("dialogs", true, 1f) { Dialogs() }
    @Test fun dialogs_light_2x() = shot("dialogs", false, 2f) { Dialogs() }
    @Test fun dialogs_dark_2x() = shot("dialogs", true, 2f) { Dialogs() }

    @Test fun picker_light_1x() = shot("picker", false, 1f) { Picker() }
    @Test fun picker_dark_1x() = shot("picker", true, 1f) { Picker() }
    @Test fun picker_light_2x() = shot("picker", false, 2f) { Picker() }
    @Test fun picker_dark_2x() = shot("picker", true, 2f) { Picker() }

    @Test fun bars_light_1x() = shot("bars", false, 1f) { Bars() }
    @Test fun bars_dark_1x() = shot("bars", true, 1f) { Bars() }
    @Test fun bars_light_2x() = shot("bars", false, 2f) { Bars() }
    @Test fun bars_dark_2x() = shot("bars", true, 2f) { Bars() }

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

private val product = sampleLink(2, "Steel pressure cooker 5 litre induction base", "https://www.amazon.in/dp/1", "amazon.in", LinkCategory.PRODUCT, "Shopping/Kitchen")

@Composable
private fun Sheet() {
    val actions = linkActionsFor(product, SourceAbility.entries.toSet(), tag = "Cooking")
    LinkActionsContent(product, actions, "Cooking") {}
}

@Composable
private fun Dialogs() {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
        FolderNamePanel("Cooking", listOf("Soups"), {}, {})
        FolderDeletePanel("Cooking/South Indian", FolderDeleteImpact(2, 12, 4), {}, {})
        AddLinkPanel(true, { null }, { _, _ -> }, {})
        DeleteLinkPanel(product.title, {}, {})
    }
}

@Composable
private fun Picker() {
    Box(Modifier.height(620.dp)) {
        FolderPicker(
            listOf("Cooking", "Cooking/South Indian", "Shopping/Kitchen", "Social/Instagram", "Websites"),
            setOf("Cooking", "Social/Instagram"), {}, {}, multi = true, mainFolder = "Cooking",
        )
    }
}

@Composable
private fun Bars() {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
        SelectionTopBar(SelectionState(setOf(1, 2, 3)), 9, selectionActionsFor(SourceAbility.entries.toSet()), {}, {}, {})
        ProcessingBanner(ProcessingState(running = true, current = 3, total = 7), 4, {}, {})
        ProcessingBanner(ProcessingState(), 3, {}, {})
        ProcessingBanner(ProcessingState(notice = ProcessingNotice.Done(1, 2, 3)), 3, {}, {})
    }
}
