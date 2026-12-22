package com.stashista.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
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
 * 26 dp logo is checked at 26 px. Record with `./gradlew :core:designsystem:recordRoborazziDebug`; check runs compare.
 *
 * Text can be drawn a little differently on Windows and Linux, so the galleries allow each pixel a small colour
 * difference and a 1 px shift, and fail when more than 0.1% of the pixels (about 300) still differ. Small changes
 * hide in that margin, so the icons, which have no text, are compared exactly.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h880dp-mdpi")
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
                listOf(48.dp, 26.dp).forEach { StashistaLogo(Modifier.size(it)) }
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
    val c = StashistaTheme.colors
    val shapes = StashistaTheme.shapes
    val t = MaterialTheme.typography
    val gap = Arrangement.spacedBy(Spacing.s)
    Column(
        Modifier.fillMaxSize().background(c.background).padding(Spacing.screenEdge),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
            StashistaLogo(Modifier.size(Sizes.logo))
            Text("Theva", style = t.titleSmall, color = c.text)
        }
        Text(
            "Search everything you saved",
            Modifier.fillMaxWidth().background(c.surface, shapes.field)
                .border(Sizes.fieldLine, c.outline, shapes.field).padding(Sizes.searchPadding),
            style = t.bodySmall,
            color = c.text2,
        )
        Row(Modifier.background(c.track, shapes.field).padding(Sizes.segmentPadding), horizontalArrangement = gap) {
            Chip("Videos", c.trackSelected, c.text)
            Chip("Shopping", c.track, c.text2)
            Chip("Others", c.track, c.text2)
        }
        Row(horizontalArrangement = gap) {
            Chip("All", c.text, c.background)
            Chip("Chosen", c.container, c.onContainer, c.primary)
            Chip("Filter", c.surface, c.text, c.outline)
        }
        Column {
            Text("All videos", style = t.titleSmall, color = c.text)
            Text("Page title", style = t.titleLarge, color = c.text)
            Text("Nothing saved yet 90", style = t.headlineSmall, color = c.text)
            Text("₹1,299  €24.50  111 / 888", style = t.titleMedium.tabular(), color = c.text)
            Text("Rows and body text. भाषा, हिन्दी, मराठी.", style = t.bodyMedium, color = c.text)
            Text("Second line, small text", style = t.bodySmall, color = c.text2)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.gridGap)) {
            repeat(3) { i -> Tile(listOf("Idli that stays soft until evening", "Irani chai", "Weekend market")[i]) }
        }
        Row(horizontalArrangement = gap, verticalAlignment = Alignment.CenterVertically) {
            Button({}, shape = shapes.button, colors = ButtonDefaults.buttonColors(c.action, c.onAction)) { Text("Add") }
            OutlinedButton({}, shape = shapes.button) { Text("Cancel") }
            Icon(StashistaIcons.HeartFilled, null, tint = c.heart)
            Icon(StashistaIcons.Heart, null, tint = c.primary)
            Icon(StashistaIcons.CheckCircle, null, tint = c.ok)
        }
        Row(horizontalArrangement = gap) {
            Chip("In stock", c.surface, c.ok)
            Chip("Delete", c.error, c.onError)
            Chip("Sold out", c.errorContainer, c.onErrorContainer)
        }
        Row(
            Modifier.fillMaxWidth().background(c.text, shapes.button).padding(Spacing.m),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Removed", style = t.bodyMedium, color = c.background)
            Text("Undo", style = t.labelLarge, color = c.inversePrimary)
        }
    }
}

@Composable
private fun Chip(label: String, fill: Color, ink: Color, edge: Color = fill) {
    val shape = StashistaTheme.shapes.filter
    Text(
        label,
        Modifier.background(fill, shape).border(Sizes.chipLine, edge, shape).padding(Spacing.m, Spacing.s),
        color = ink,
        style = MaterialTheme.typography.labelMedium,
    )
}

@Composable
private fun Tile(title: String) {
    val c = StashistaTheme.colors
    Column(
        Modifier.width(104.dp).clip(StashistaTheme.shapes.card).background(c.surface)
            .border(Sizes.cardLine, c.line, StashistaTheme.shapes.card),
    ) {
        Box(Modifier.fillMaxWidth().height(Sizes.cardPicture).background(c.surfaceHigh)) {
            Text(
                "1:08",
                Modifier.align(Alignment.BottomStart).padding(Sizes.badgeInset)
                    .background(ThevaFixed.badge, RoundedCornerShape(Sizes.badgeCorner))
                    .padding(horizontal = Sizes.tagPadding),
                color = ThevaFixed.onBadge,
                style = StashistaType.tag,
            )
        }
        Column(
            Modifier.padding(Sizes.cardTextStart, Sizes.cardTextTop, Sizes.cardTextEnd, Sizes.cardTextBottom),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.labelMedium,
                color = c.text,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "Food",
                Modifier.background(c.container, RoundedCornerShape(Sizes.tagCorner))
                    .padding(horizontal = Sizes.tagPadding),
                style = StashistaType.tag,
                color = c.textSoft,
            )
            Text("Instagram", style = MaterialTheme.typography.labelSmall, color = c.textSoft, maxLines = 1)
        }
    }
}

private fun allIcons() = with(StashistaIcons) {
    listOf(
        Home, Products, Websites, Folder, Settings, Back, Forward, ChevronRight, ChevronDown, ChevronUp, Add,
        Remove, Close, Check, Search, List, More, Sort, Filter, Tidy, Share, Send, Edit, Delete, Refresh, Sync,
        History, Browser, OpenExternal, Play, Cart, Heart, HeartFilled, CheckCircle, Info, Warning, Lock, Key,
        Person, People, Mail, Phone, Place, Company, Notes,
        Grid, Store, PlayCircle, Clock, Tag, Device, File, Gift, Paste, Undo, Copy, Bring, Download, Cloud, Moon,
        TextSize, Columns, Shield, Help, Tune, MoreAcross, Spark, YouTube, Instagram, Pinterest, TikTok,
        Food, Cup, Plane, Music, Shirt, Flower, Dumbbell, Code, Book, Paw, Newspaper, Palette, Film, Graduation, Coin, Controller,
        Smile, Briefcase,
    )
}
