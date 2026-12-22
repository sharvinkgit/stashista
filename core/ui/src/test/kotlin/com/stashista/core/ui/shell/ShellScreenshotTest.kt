package com.stashista.core.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.ProcessingState
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every shell part once, at the design's 412 dp width. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2000dp-xhdpi")
class ShellScreenshotTest {

    @Test fun light() = shot("light", false)
    @Test fun dark() = shot("dark", true)

    private fun shot(name: String, dark: Boolean) = captureRoboImage(
        filePath = "src/test/screenshots/shell_$name.png",
        roborazziOptions = RoborazziOptions(
            compareOptions = RoborazziOptions.CompareOptions(
                changeThreshold = 0.001f,
                imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
            ),
        ),
    ) {
        StashistaTheme(darkTheme = dark) { Gallery() }
    }
}

@Composable
private fun Gallery() {
    Column(Modifier.width(412.dp).background(StashistaTheme.colors.background), Arrangement.spacedBy(4.dp)) {
        AppHeader({}, {}, {})
        SearchField("", {}, "Search everything you saved")
        SegmentSwitch(
            listOf(
                Segment("Videos", StashistaIcons.YouTube),
                Segment("Shopping", StashistaIcons.Products),
                Segment("Others", StashistaIcons.MoreAcross),
            ),
            0,
            {},
        )
        Column {
            ChipRow {
                SourceChip("All", true, {})
                SourceChip("YouTube", false, {}, icon = StashistaIcons.YouTube)
                SourceChip("Instagram", false, {}, icon = StashistaIcons.Instagram)
                SourceChip("Pinterest", false, {}, icon = StashistaIcons.Pinterest)
                SourceChip("Facebook", false, {}, icon = StashistaIcons.Facebook)
            }
            ChipRow {
                FilterChip("Newest", {}, icon = StashistaIcons.Sort, trailing = StashistaIcons.ChevronDown)
                FilterChip("Unwatched", {}, selected = true, icon = StashistaIcons.PlayCircle)
                FilterChip("Shop", {}, count = 2, icon = StashistaIcons.Store)
                FilterChip("Short videos", {}, selected = false, icon = StashistaIcons.Clock)
                FilterChip("Favourites", {}, selected = false, icon = StashistaIcons.Heart)
            }
        }
        WaitingStrip(ProcessingState(running = true, current = 3, total = 7), 0, {}, {})
        WaitingStrip(ProcessingState(), 2, {}, {})
        HeadingRow("All videos", count = "90 items", onClear = {})
        TitleBar("Settings", {}) { IconTouch(StashistaIcons.Search, "Search", {}) }
        Column(Modifier.width(412.dp), Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Keep my things", {})
                OutlineButton("Delete all 9", {}, danger = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineButton("Open map", {}, small = true)
                PrimaryButton("Paste", {}, small = true, icon = StashistaIcons.Paste)
            }
            AppTextField("", {}, placeholder = "Paste a link, number or address") {
                PrimaryButton("Paste", {}, small = true, icon = StashistaIcons.Paste)
            }
            AppTextField("ab", {}, label = "Your name", error = "Use 3 to 20 characters.")
            SectionLabel("Easier to see")
            RowBox {
                BoxRow("Text size", icon = StashistaIcons.TextSize, value = "Normal", onClick = {})
                BoxDivider()
                BoxRow("Video preferences", icon = StashistaIcons.Tune, second = "Your favourite apps and sorting", onClick = {})
                BoxDivider()
                ToggleRow("Dark mode", false, {}, icon = StashistaIcons.Moon)
                BoxDivider()
                ToggleRow("Ask before removing", true, {}, icon = StashistaIcons.Warning)
            }
        }
        SheetPanel("Sort", {}) {
            SheetChoice("Newest", {}, selected = true)
            SheetChoice("Oldest", {}, selected = false)
            SheetChoice("Remove", {}, icon = StashistaIcons.Delete, danger = true)
        }
        Toast(ToastMessage("Removed", "Undo"), {})
        StateMessage("Nothing saved yet", "In any app, tap Share and choose Link Nest.", actionLabel = "How to save")
        BottomBar(BarTab.HOME, {}, {})
    }
}
