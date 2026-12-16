package com.stashista.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A small gallery of the theme in light and dark, and the icons, at 1 px per dp so the files stay small and the
 * 24 dp logo is checked at 24 px. Record with `./gradlew :core:designsystem:recordRoborazziDebug`; check runs compare.
 *
 * Text can be drawn a little differently on Windows and Linux, so the galleries allow each pixel a small colour
 * difference and a 1 px shift, and fail when more than 0.1% of the pixels (about 300) still differ. Small changes
 * hide in that margin, so the icons, which have no text, are compared exactly.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h880dp-mdpi")
class ThemeGalleryScreenshotTest {

    @Test
    fun light() = capture(dark = false)

    @Test
    fun dark() = capture(dark = true)

    /** Icons and logo without text draw the same on every system, so any changed pixel fails. */
    @Test
    fun icons() = captureRoboImage("src/test/screenshots/icons.png") {
        StashistaTheme(darkTheme = false) {
            val colors = StashistaTheme.colors
            FlowRow(
                Modifier.width(360.dp).background(colors.background).padding(Spacing.s),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                allIcons().forEach { Icon(it, null, tint = colors.text) }
                listOf(48.dp, 24.dp, 20.dp).forEach { Icon(StashistaIcons.Logo, null, Modifier.size(it), tint = colors.text) }
            }
        }
    }

    private fun capture(dark: Boolean) = captureRoboImage(
        filePath = "src/test/screenshots/theme_gallery_${if (dark) "dark" else "light"}.png",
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
    val colors = StashistaTheme.colors
    val shapes = StashistaTheme.shapes
    val gap = Arrangement.spacedBy(Spacing.s)
    Column(
        Modifier.fillMaxSize().background(colors.background).padding(Spacing.screenEdge),
        verticalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Icon(StashistaIcons.Logo, null, Modifier.size(48.dp), tint = colors.primary)
            Text("Stashista", style = MaterialTheme.typography.headlineSmall, color = colors.text)
            Icon(StashistaIcons.Logo, null, Modifier.size(24.dp), tint = colors.text)
            Icon(StashistaIcons.Logo, null, Modifier.size(20.dp), tint = colors.text)
        }
        Column {
            val t = MaterialTheme.typography
            Text("Weekend kitchen", style = t.titleLarge, color = colors.text)
            Text("Section title", style = t.titleMedium, color = colors.text)
            Text("₹1,299  €24.50  £18.00  111 / 888", style = t.titleMedium.tabular(), color = colors.text)
            Text("Body text that wraps onto a second line on a narrow screen.", style = t.bodyLarge, color = colors.text)
            Text("Secondary text in text2", style = t.bodySmall, color = colors.text2)
            Text("Bottom bar label", style = t.labelMedium, color = colors.text2)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Button({}, shape = shapes.button) { Text("Save") }
            FilledTonalButton({}, shape = shapes.button) { Text("Sort") }
            OutlinedButton({}, shape = shapes.button) { Text("Cancel") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            repeat(3) { i -> Tile(listOf("Idli that stays soft until evening", "Irani chai", "Weekend market")[i]) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Text("In stock", color = colors.ok, style = MaterialTheme.typography.labelLarge)
            Text(
                "Sold out",
                Modifier.clip(shapes.button).background(colors.errorContainer).padding(Spacing.s, Spacing.xs),
                color = colors.onErrorContainer,
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                "All links",
                Modifier.clip(shapes.button).background(colors.container).padding(Spacing.s, Spacing.xs),
                color = colors.onContainer,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        FlowRow(horizontalArrangement = gap, verticalArrangement = gap) {
            Palette.entries.forEach { Swatch(it.name, it.colors(colors.isDark)) }
            Swatch("Custom", customAccentColors(0xFFFFD400.toInt(), colors.isDark))
        }
    }
}

@Composable
private fun Tile(title: String) {
    val colors = StashistaTheme.colors
    Column(
        Modifier.width(104.dp).clip(StashistaTheme.shapes.tile).background(colors.surface).padding(Spacing.s),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        val image = Modifier.fillMaxWidth().aspectRatio(1f).clip(StashistaTheme.shapes.tileImage)
        Box(image.background(colors.surfaceHigh))
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.text,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text("Instagram", style = MaterialTheme.typography.bodySmall, color = colors.text2, maxLines = 1)
    }
}

@Composable
private fun Swatch(name: String, c: StashistaColors) {
    Column(
        Modifier.clip(StashistaTheme.shapes.button).background(c.container).padding(Spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(32.dp).clip(StashistaTheme.shapes.button).background(c.primary))
        Text(name, style = MaterialTheme.typography.labelMedium, color = c.onContainer)
    }
}

private fun allIcons() = with(StashistaIcons) {
    listOf(
        Home, Products, Websites, Folder, Settings, Back, Forward, ChevronRight, ChevronDown, ChevronUp, Add,
        Remove, Close, Check, Search, List, More, Sort, Filter, Tidy, Share, Send, Edit, Delete, Refresh, Sync,
        History, Browser, OpenExternal, Play, Cart, Heart, HeartFilled, CheckCircle, Info, Warning, Lock, Key,
        Person, People, Mail, Phone, Place, Company, Notes,
    )
}
