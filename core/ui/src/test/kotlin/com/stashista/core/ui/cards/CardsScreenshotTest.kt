package com.stashista.core.ui.cards

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.ColorImage
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.request.SuccessResult
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkKind
import com.stashista.core.ui.LocalLinkImageLoader
import com.stashista.core.ui.sampleLink
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every card at the design's 412 dp. Pictures are plain drawn blocks: "test://width/height". */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h1000dp-mdpi")
class CardsScreenshotTest {
    @get:Rule val rule = createComposeRule()

    @Test fun light() = shot(false)
    @Test fun dark() = shot(true)

    private fun shot(dark: Boolean) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val loader = ImageLoader.Builder(context)
            .coroutineContext(Dispatchers.Unconfined)
            .components {
                add { chain ->
                    val (w, h) = chain.request.data.toString().removePrefix("test://").split('/').map { it.toInt() }
                    SuccessResult(ColorImage(0xFF5B7F95.toInt(), w, h), chain.request, DataSource.MEMORY)
                }
            }
            .build()
        rule.setContent {
            StashistaTheme(darkTheme = dark) {
                CompositionLocalProvider(LocalLinkImageLoader provides loader) { Gallery() }
            }
        }
        // Waits, so the pictures that a cover strip adds once it knows the shapes are there too.
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/cards_${if (dark) "dark" else "light"}_1x.png",
            roborazziOptions = RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(
                    changeThreshold = 0.001f,
                    imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
                ),
            ),
        )
    }
}

@androidx.compose.runtime.Composable
private fun Gallery() {
    val video = sampleLink(1, "How to tie a tie knot").copy(imageUrl = "test://320/180", durationSec = 68, socialApp = "YouTube")
    val product = sampleLink(4, "Steel table lamp", domain = "flipkart.com", category = LinkCategory.PRODUCT, price = "₹385", originalPrice = "₹500")
        .copy(imageUrl = "test://200/200")
    val cards = listOf(
        video to listOf("Design", "Tips"),
        video.copy(id = 2, title = "Solo winter camping at a very high mountain pass in heavy snow", imageUrl = "test://90/160", favourite = true) to
            listOf("Travel", "Snow", "Camping", "Winter"),
        video.copy(id = 3, title = "No picture", imageUrl = null, durationSec = null, socialApp = "Instagram") to emptyList(),
        product to listOf("Lamp", "Home"),
        product.copy(id = 5, title = "Saree", soldOut = true, inCart = true) to listOf("Saree"),
        product.copy(id = 6, title = "Price not found", price = null, originalPrice = null) to emptyList(),
    )
    val place = sampleLink(7, "City palace", domain = "").copy(kind = LinkKind.MAP, detail = "Old Town, Riverside, Northern District")
    val page = sampleLink(8, "10 rules for readable screens", domain = "www.example.com").copy(favourite = true)
    val columns = cardColumns(412.dp)
    LazyColumn(Modifier.width(412.dp).height(1000.dp).background(StashistaTheme.colors.background).padding(top = Spacing.s)) {
        cardRows(cards, columns, { it.first.id }) { (link, tags) -> MediaCard(link, tags, {}, {}, {}, {}) }
        item {
            Column(Modifier.padding(horizontal = Spacing.screenEdge), verticalArrangement = Arrangement.spacedBy(Spacing.gridGap)) {
                OtherRow(place, listOf("Travel", "Pune"), {}, {}, {}, {})
                OtherRow(page, listOf("Design"), {}, {}, {}, {})
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GroupTile("Food", "20 videos", listOf("test://90/160", "test://160/120", "test://200/200"), {}, Modifier.weight(1f))
                    GroupTile("YouTube", "9 videos", listOf("test://320/180", "test://90/160", "test://90/160"), {}, Modifier.weight(1f), StashistaIcons.YouTube)
                }
                Column {
                    GroupRow("Test Kitchen", "9 videos on Facebook", "test://320/180", {}, last = false)
                    GroupRow("Creator not known", "2 videos", null, {}, first = false)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    TopicCircle("Food", "test://200/200", chosen = true, {})
                    TopicCircle("Snack", "test://90/160", chosen = false, {})
                }
            }
        }
    }
}
