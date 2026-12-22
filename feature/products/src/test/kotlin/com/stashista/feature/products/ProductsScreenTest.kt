package com.stashista.feature.products

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import coil3.ColorImage
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.request.SuccessResult
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppSettings
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakeSettingsRepository
import com.stashista.core.ui.LocalAppServices
import com.stashista.core.ui.LocalLinkImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** At the design's 412 dp. Pictures are plain drawn blocks: "test://width/height/colour". */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h860dp-mdpi")
class ProductsScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test fun light() {
        show()
        shot("shopping_light")
    }

    @Test fun dark() {
        show(dark = true)
        shot("shopping_dark")
    }

    @Test fun aTickedFilterShowsItsNumberOnTheChip() {
        show()
        rule.onNodeWithText("Type").performClick()
        rule.waitUntil(5_000) { shown("Lamp") }
        // The sheet's row is above the card tags of the same name.
        rule.onAllNodes(hasText("Lamp") and isToggle).get(0).performClick()
        rule.waitUntil(5_000) { shown("Show 2 items") }
        rule.onNodeWithText("Show 2 items").performClick()
        rule.waitUntil(5_000) { !shown("Show 2 items") }
        rule.onNode(hasText("Type") and hasText("1")).assertExists()
        shot("shopping_filtered")
    }

    private val isToggle = isToggleable()

    private fun shown(text: String) = rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun show(dark: Boolean = false) {
        val services = FakeAppServices(settings = FakeSettingsRepository(AppSettings(username = "tester")))
        runBlocking { (services.links as FakeLinkRepository).update { sample } }
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext<Context>())
            .coroutineContext(Dispatchers.Unconfined)
            .components {
                add { chain ->
                    val (w, h, colour) = chain.request.data.toString().removePrefix("test://").split('/')
                    SuccessResult(ColorImage(colour.toLong(16).toInt(), w.toInt(), h.toInt()), chain.request, DataSource.MEMORY)
                }
            }
            .build()
        rule.setContent {
            StashistaTheme(darkTheme = dark) {
                CompositionLocalProvider(LocalAppServices provides services, LocalLinkImageLoader provides loader) {
                    Box(Modifier.fillMaxSize().background(StashistaTheme.colors.background)) {
                        ProductsScreen(services, FakeAppNavigator())
                    }
                }
            }
        }
        rule.waitUntil(5_000) { shown("All products") && shown("₹385 to ₹3,465") }
        rule.waitForIdle()
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/$name.png",
            roborazziOptions = RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(
                    changeThreshold = 0.001f,
                    imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
                ),
            ),
        )
    }
}

private val colours = listOf("ff5b7f95", "ff9c6b4f", "ff6f8f5a", "ff8a5a83")

private fun product(id: Int, title: String, shop: String, price: String, tag: String) = LinkItem(
    id = id + 1L, url = "https://$shop.in/p/$id", canonicalKey = "k$id", title = title, domain = "$shop.in",
    category = LinkCategory.PRODUCT, folderPath = "Shopping/Products/$tag", price = price,
    imageUrl = "test://120/160/${colours[id % colours.size]}", createdAt = 10_000L - id, updatedAt = 10_000L - id,
    favourite = id % 4 == 3,
)

private val sample = listOf(
    product(0, "Sample desk lamp, red", "flipkart", "₹385", "Lamp"),
    product(1, "Blue cotton long shirt", "myntra", "₹746", "Kurta"),
    product(2, "Matte finish lip colour", "nykaa", "₹3,465", "Makeup"),
    product(3, "Pink printed cloth", "meesho", "₹387", "Saree"),
    product(4, "Study table lamp", "flipkart", "₹470", "Lamp"),
    product(5, "Festive set in maroon", "myntra", "₹1,795", "Set"),
    product(6, "Glossy lip tint", "nykaa", "₹539", "Makeup"),
    product(7, "Stone work saree", "meesho", "₹491", "Saree"),
    product(8, "Golden bead light", "amazon", "₹581", "Decor"),
)
