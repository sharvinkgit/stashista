package com.stashista.feature.home

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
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
import com.stashista.core.model.LinkKind
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakeSettingsRepository
import com.stashista.core.ui.LocalAppServices
import com.stashista.core.ui.LocalLinkImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
class HomeScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aTagChipReturnsToTheOldScrollPlace() {
        // Every third video has the tag, so the tagged list is much shorter.
        show(List(60) { video(it, "Video $it", tag = if (it % 3 == 0) "Food" else "Travel") })
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(10)
        rule.waitForIdle()
        val before = position()
        val card = rule.onAllNodes(hasContentDescription("tags Food", substring = true)).fetchSemanticsNodes().first()
        val action = card.config.getOrNull(SemanticsActions.CustomActions)!!.first { it.label.endsWith("Food") }
        rule.runOnUiThread { action.action() }
        rule.waitUntil(3_000) { shown("20 items") }
        rule.onNodeWithContentDescription("Remove tag Food").performClick()
        rule.waitUntil(3_000) { position() == before }
        assertEquals(before, position())
    }

    @Test fun videosLight() = shot("videos", dark = false, shelf = null)

    @Test fun videosDark() = shot("videos", dark = true, shelf = null)

    @Test fun shoppingLight() = shot("shopping", dark = false, shelf = "Shopping")

    @Test fun othersLight() = shot("others", dark = false, shelf = "Others")

    private fun position(): Float = rule.onNode(hasScrollToIndexAction()).fetchSemanticsNode()
        .config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun shown(text: String) = rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun show(links: List<LinkItem>, dark: Boolean = false) {
        val services = FakeAppServices(settings = FakeSettingsRepository(AppSettings(username = "tester")))
        runBlocking { (services.links as FakeLinkRepository).update { links } }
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
                        HomeScreen(services, FakeAppNavigator())
                    }
                }
            }
        }
        rule.waitUntil(5_000) { shown("All videos") }
        rule.waitForIdle()
    }

    private fun shot(name: String, dark: Boolean, shelf: String?) {
        show(sample, dark)
        if (shelf != null) {
            rule.onNodeWithText(shelf).performClick()
            rule.waitUntil(5_000) { shown("All ${shelf.lowercase()}") }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/home_${name}_${if (dark) "dark" else "light"}.png",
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

private fun item(id: Int, title: String, domain: String, category: LinkCategory, tag: String, picture: String?) = LinkItem(
    id = id + 1L, url = "https://$domain/p/$id", canonicalKey = "k$id", title = title, domain = domain, category = category,
    folderPath = "Cooking/$tag", imageUrl = picture?.let { "test://$it/${colours[id % colours.size]}" },
    createdAt = 10_000L - id, updatedAt = 10_000L - id, favourite = id % 4 == 3,
)

private fun video(id: Int, title: String, app: String = "YouTube", tag: String = "Food", seconds: Int? = null) =
    item(id, title, "${app.lowercase()}.com", LinkCategory.SOCIAL, tag, if (app == "YouTube") "320/180" else "90/160")
        .copy(socialApp = app, durationSec = seconds)

private fun product(id: Int, title: String, shop: String, price: String, tag: String) =
    item(id, title, "$shop.in", LinkCategory.PRODUCT, tag, "120/160").copy(price = price)

private fun other(id: Int, title: String, detail: String, kind: LinkKind, tag: String, domain: String = "") =
    item(id, title, domain, LinkCategory.WEBSITE, tag, null).copy(kind = kind, detail = detail)

private val sample = listOf(
    video(0, "Lettering basics in one minute", tag = "Design", seconds = 68),
    video(1, "How to fold a paper boat", "Instagram", "Craft"),
    video(2, "Street corner noodles", "Pinterest"),
    video(3, "Five minute morning toast", "Facebook", "Breakfast"),
    video(4, "A winter walk over the high pass", tag = "Travel", seconds = 1257),
    video(5, "The dog that says hello", "Instagram", "Funny"),
    video(6, "Green chutney at home", "Pinterest", "Dinner"),
    video(7, "Why otters hold hands", "Facebook", "Wildlife"),
    video(8, "Six quick rice recipes", seconds = 853),
    product(20, "Sample desk lamp, red", "amazon", "₹385", "Lamp"),
    product(21, "Blue cotton long shirt", "myntra", "₹746", "Clothes"),
    product(22, "Matte finish lip colour", "nykaa", "₹3,465", "Makeup"),
    product(23, "Pink printed cloth", "meesho", "₹387", "Clothes"),
    product(24, "Study table lamp", "flipkart", "₹470", "Lamp"),
    product(25, "Festive set in maroon", "myntra", "₹1,795", "Set"),
    other(40, "Old stone fort", "Market Road, Sample Town", LinkKind.MAP, "Travel"),
    other(41, "10 rules for clear screens", "", LinkKind.LINK, "Design", "example.org"),
    other(42, "Plumber", "00000 10001", LinkKind.PHONE, "Home"),
    other(43, "Paneer masala recipe", "", LinkKind.LINK, "Food", "recipes.example.com"),
    other(44, "Harbour gate", "Harbour Road, Sample City", LinkKind.MAP, "Travel"),
    other(45, "Mountain kingdom", "", LinkKind.LINK, "Travel", "example.net"),
)
