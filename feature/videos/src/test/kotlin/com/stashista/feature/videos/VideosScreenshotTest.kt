package com.stashista.feature.videos

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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
import com.stashista.core.model.Creator
import com.stashista.core.model.CreatorSite
import com.stashista.core.model.MatchStrength
import com.stashista.core.model.SiteKind
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.ui.LocalAppServices
import com.stashista.core.ui.LocalLinkImageLoader
import com.stashista.feature.videos.all.VideosScreen
import com.stashista.feature.videos.creator.CreatorProfileScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The design's 412 dp with made-up videos. Pictures are plain drawn blocks: "test://width/height". */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h850dp-mdpi")
class VideosScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val services = FakeAppServices()
    private val kitchen = Creator(
        "pinterest:meera", "Pinterest", "meera", "Meera's Kitchen", "https://www.pinterest.com/meera/", followers = 1_200_000,
        updatedAt = 1,
    )
    private val travel = Creator("youtube:ravi", "YouTube", "ravi", "Ravi Travels", "https://www.youtube.com/@ravi", updatedAt = 1)

    private fun fill() = runBlocking {
        services.creators.upsert(kitchen)
        services.creators.upsert(travel)
        val titles = listOf("How to fold a paper boat", "Quick tomato rice", "A walk in the old town", "Fix a leaking tap", "Ginger tea", "Morning stretches")
        val tags = listOf("Food", "Snack", "Travel", "Home", "Drinks", "Health", "Dinner", "Tips", "Learn", "Easy", "Garden", "Cars")
        val apps = listOf("YouTube", "Instagram", "Pinterest", "Facebook")
        (services.links as FakeLinkRepository).update {
            (1..24).map { i ->
                val app = apps[i % 4]
                val creator = when {
                    app == "Pinterest" -> kitchen
                    app == "YouTube" -> travel
                    else -> null
                }
                LinkItem(
                    id = i.toLong(), url = "https://example.com/v/$i", canonicalKey = "k$i", title = titles[i % titles.size],
                    domain = "example.com", category = LinkCategory.SOCIAL,
                    folderPath = "Social/$app/${tags[if (i % 4 == 2) i % 3 else i % tags.size]}", socialApp = app,
                    creatorId = creator?.id, imageUrl = if (i % 4 == 0) "test://320/180" else "test://90/160",
                    durationSec = if (i % 4 == 0) 60 * i + 8 else null, favourite = i % 5 == 0, createdAt = 100L - i, updatedAt = 1,
                )
            }
        }
    }

    private fun show(dark: Boolean, content: @Composable () -> Unit) {
        fill()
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
                CompositionLocalProvider(LocalAppServices provides services, LocalLinkImageLoader provides loader, content = content)
            }
        }
    }

    private fun await(text: String) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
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

    private fun videos(dark: Boolean = false) = show(dark) { VideosScreen(services, FakeAppNavigator()) }

    @Test fun all() {
        videos()
        await("24 videos")
        shot("videos_all_light")
    }

    @Test fun tags() {
        videos()
        await("24 videos")
        rule.onAllNodesWithText("Tags")[0].performClick()
        await("Most used tags")
        shot("videos_tags_light")
    }

    @Test fun creators() {
        videos()
        await("24 videos")
        rule.onAllNodesWithText("Creator")[0].performClick()
        await("Meera's Kitchen")
        shot("creators_light")
    }

    @Test fun profile() {
        show(false) { CreatorProfileScreen(services, FakeAppNavigator(), kitchen.id) }
        await("You save")
        shot("creator_profile_light")
    }

    /** One person on two apps, with a website and the question about a third, on a small phone with large text. */
    @Test
    @Config(qualifiers = "w360dp-h1500dp-mdpi", fontScale = 1.36f)
    fun joinedProfile() {
        val tube = Creator("youtube:meera.cooks", "YouTube", "meera.cooks", "Meera's Kitchen", "https://www.youtube.com/@meera", followers = 8_400, updatedAt = 1)
        val insta = Creator("instagram:meeracooks", "Instagram", "meeracooks", null, "https://www.instagram.com/meeracooks/", updatedAt = 1)
        runBlocking {
            services.creators.upsert(tube)
            services.creators.upsert(insta)
            services.creators.upsert(kitchen)
            services.creators.join(kitchen.id, tube.id)
            services.creators.suggestMatch(kitchen.id, insta.id, MatchStrength.STRONG)
            services.creators.putSites(kitchen.id, listOf(CreatorSite(0, kitchen.id, "https://shop.example/", "meeraspices.example", SiteKind.SHOP, false)))
        }
        show(false) { CreatorProfileScreen(services, FakeAppNavigator(), kitchen.id) }
        await("Same creator?")
        await("meeraspices.example")
        shot("creator_joined_large_text")
    }

    @Test fun profileDark() {
        show(true) { CreatorProfileScreen(services, FakeAppNavigator(), kitchen.id) }
        await("You save")
        shot("creator_profile_dark")
    }
}
