package com.stashista.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkSort
import com.stashista.core.model.StepRange
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Light and dark, normal and 2x text, 1 px per dp. Record with
 * `./gradlew :core:ui:recordRoborazziDebug -Proborazzi.test.verify=false`. Same tolerance as the theme gallery:
 * text may differ a little between Windows and Linux.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h3000dp-mdpi")
class ComponentsScreenshotTest {

    @Test fun links_light_1x() = shot("links", false, 1f) { Links(1f) }
    @Test fun links_dark_1x() = shot("links", true, 1f) { Links(1f) }
    @Test fun links_light_2x() = shot("links", false, 2f) { Links(2f) }
    @Test fun links_dark_2x() = shot("links", true, 2f) { Links(2f) }

    @Test fun products_light_1x() = shot("products", false, 1f) { Products(1f) }
    @Test fun products_dark_1x() = shot("products", true, 1f) { Products(1f) }
    @Test fun products_light_2x() = shot("products", false, 2f) { Products(2f) }
    @Test fun products_dark_2x() = shot("products", true, 2f) { Products(2f) }

    @Test fun states_light_1x() = shot("states", false, 1f) { States(1f) }
    @Test fun states_dark_1x() = shot("states", true, 1f) { States(1f) }
    @Test fun states_light_2x() = shot("states", false, 2f) { States(2f) }
    @Test fun states_dark_2x() = shot("states", true, 2f) { States(2f) }

    @Test fun menus_light_1x() = shot("menus", false, 1f) { Menus() }
    @Test fun menus_dark_1x() = shot("menus", true, 1f) { Menus() }
    @Test fun menus_light_2x() = shot("menus", false, 2f) { Menus() }
    @Test fun menus_dark_2x() = shot("menus", true, 2f) { Menus() }

    @Test fun slider_light_1x() = shot("slider", false, 1f) { Sliders() }
    @Test fun slider_dark_1x() = shot("slider", true, 1f) { Sliders() }
    @Test fun slider_light_2x() = shot("slider", false, 2f) { Sliders() }
    @Test fun slider_dark_2x() = shot("slider", true, 2f) { Sliders() }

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

private val gap = Arrangement.spacedBy(Spacing.gridGap)

@Composable
private fun Links(scale: Float) {
    // 3 across at normal size, 2 from 1.5 times (DESIGN.md section 10).
    val w = if (scale >= 1.5f) 156.dp else 104.dp
    val tile = Modifier.width(w)
    val video = sampleLink(2, "Reel: 5 minute rasam", "https://www.instagram.com/reel/xyz/", "instagram.com")
    val site = sampleLink(3, "How to season a cast iron pan", "https://www.seriouseats.com/pan", "seriouseats.com", LinkCategory.WEBSITE, "Websites")
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
        FlowRow(horizontalArrangement = gap, verticalArrangement = gap) {
            LinkTile(sampleLink(), {}, tile)
            LinkTile(video, {}, tile, selected = true)
            LinkTile(site, {}, tile)
            FolderLinkTile(site, {}, tile)
        }
        Column {
            LinkRow(sampleLink(), {})
            LinkRow(site, {}, selected = true)
        }
    }
}

@Composable
private fun Products(scale: Float) {
    val w = if (scale >= 1.5f) 328.dp else 158.dp
    val card = Modifier.width(w)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.productGridGap), verticalArrangement = Arrangement.spacedBy(Spacing.productGridGap)) {
        val p = sampleLink(1, "Steel pressure cooker 5 litre induction base", "https://www.amazon.in/dp/1", "amazon.in", LinkCategory.PRODUCT, "Shopping/Kitchen")
        ProductCard(p.copy(price = "₹1,299", originalPrice = "₹1,799"), {}, {}, card)
        ProductCard(p.copy(id = 2, price = "₹649", soldOut = true), {}, {}, card)
        ProductCard(p.copy(id = 3, price = "₹2,450", priceApprox = true, inCart = true), {}, {}, card)
        ProductCard(p.copy(id = 4, isOrder = true), {}, {}, card)
    }
}

@Composable
private fun States(scale: Float) {
    val h = (260 * scale).dp
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
        Box(Modifier.height(h)) { LoadingBlocks(delayMillis = 0) }
        Box(Modifier.height(h)) {
            EmptyState("Nothing saved yet.", "In any app, tap Share and pick Stashista. The link lands here, already sorted.", actionLabel = "Add your first link")
        }
        Box(Modifier.height(h)) { ErrorState("Links could not be loaded.", Failure.STORAGE, {}) }
    }
}

@Composable
private fun Menus() {
    val colors = StashistaTheme.colors
    val menuBox = Modifier.clip(StashistaTheme.shapes.menu).background(colors.surface)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            androidx.compose.material3.Text("Home", style = androidx.compose.material3.MaterialTheme.typography.headlineSmall, color = colors.text)
            SelectionChip(sampleMenu(), Modifier.weight(1f, fill = false))
            CategoryButton(sampleMenu(), {})
        }
        SearchField("rasam", {}, "Search links")
        SortButton(LinkSort.NEWEST, {})
        Box(menuBox) { SortMenuContent(LinkSort.NEWEST, LinkSort.entries) {} }
        Box(menuBox) { CategoryMenuContent(sampleMenu()) {} }
    }
}

@Composable
private fun Sliders() {
    val stops = StepRange.of(64990.0)!!
    val followers = StepRange.of(1_240_000.0)!!
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
        // Full range, two currencies.
        StepRangePanel(stops, RangeKind.PRICE, {}, {}, {}, currency = "₹", currencies = listOf("₹", "$"))
        // Moved: Reset is on. The two labels crowd each other and keep their distance.
        StepRangePanel(stops.withLow(12).withHigh(14), RangeKind.PRICE, {}, {}, {}, currency = "₹")
        // Followers, handle at the very end: the label stays inside the panel.
        StepRangePanel(followers.withLow(followers.stops.lastIndex - 1), RangeKind.FOLLOWERS, {}, {}, {})
    }
}
