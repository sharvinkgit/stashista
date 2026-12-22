package com.stashista.feature.websites

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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
import com.stashista.core.model.fake.FakeLinkOpener
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakeSettingsRepository
import com.stashista.core.ui.LocalAppServices
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** At the design's 412 dp. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h860dp-mdpi")
class WebsitesScreenTest {
    @get:Rule val rule = createComposeRule()

    private val opener = FakeLinkOpener()
    private val services = FakeAppServices(settings = FakeSettingsRepository(AppSettings(username = "tester")), opener = opener)

    @Test fun light() {
        show()
        rule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/others_light.png",
            roborazziOptions = RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(
                    changeThreshold = 0.001f,
                    imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
                ),
            ),
        )
    }

    @Test fun openingMarksAsRead() {
        show()
        rule.onNodeWithContentDescription("Plumber", substring = true).performClick()
        rule.waitUntil(5_000) { stored("Plumber").seenAt != null }
        assertEquals(listOf("Plumber"), opener.openedItems.map { it.title })
        assertNotNull(stored("Plumber").seenAt)
    }

    private fun stored(title: String) = runBlocking { services.links.observeAll().first() }.first { it.title == title }

    private fun show() {
        runBlocking { (services.links as FakeLinkRepository).update { sample } }
        rule.setContent {
            StashistaTheme(darkTheme = false) {
                CompositionLocalProvider(LocalAppServices provides services) {
                    Box(Modifier.fillMaxSize().background(StashistaTheme.colors.background)) {
                        WebsitesScreen(services, FakeAppNavigator())
                    }
                }
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("6 items")).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }
}

private fun other(id: Int, title: String, detail: String, kind: LinkKind, tag: String, domain: String = "") = LinkItem(
    id = id + 1L, url = "https://$domain/p/$id", canonicalKey = "k$id", title = title, detail = detail, domain = domain,
    kind = kind, category = LinkCategory.WEBSITE, folderPath = "Cooking/$tag", createdAt = 10_000L - id,
    updatedAt = 10_000L - id, favourite = id % 3 == 2,
)

private val sample = listOf(
    other(0, "10 rules for clear screens", "", LinkKind.LINK, "Design", "example.org"),
    other(1, "Old stone fort", "Market Road, Sample Town, Sample State", LinkKind.MAP, "Travel"),
    other(2, "Paneer masala recipe", "", LinkKind.LINK, "Food", "recipes.example.com"),
    other(3, "Plumber", "00000 10001", LinkKind.PHONE, "Home"),
    other(4, "Harbour gate", "Harbour Road, Sample City", LinkKind.MAP, "Travel"),
    other(5, "Mountain kingdom", "", LinkKind.LINK, "Travel", "example.net"),
)
