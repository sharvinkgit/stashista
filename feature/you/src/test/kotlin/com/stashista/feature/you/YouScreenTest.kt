package com.stashista.feature.you

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
class YouScreenTest {
    @get:Rule val rule = createComposeRule()

    private val services = FakeAppServices(settings = FakeSettingsRepository(AppSettings()))
    private val library = services.links as FakeLinkRepository

    @Test fun profileLight() {
        runBlocking {
            services.settings.update { it.copy(username = "tester") }
            library.update { listOf(item(1, favourite = true), item(2), item(3)) }
        }
        show { ProfileScreen(services, FakeAppNavigator()) }
        waitFor("Favourites")
        shot("profile_light")
    }

    @Test fun removedLightAndBringBack() {
        runBlocking {
            library.update { listOf(item(1), item(2)) }
            library.delete(listOf(1L, 2L))
        }
        show { RemovedScreen(services, FakeAppNavigator()) }
        waitFor("Saved thing 1")
        shot("removed_light")

        rule.onNodeWithContentDescription("Bring back Saved thing 1").performClick()
        rule.waitUntil(5_000) { kept().isNotEmpty() }
        assertEquals(listOf("Saved thing 1"), kept().map { it.title })
        assertEquals(listOf(2L), runBlocking { library.observeRemoved().first() }.map { it.link.id })
    }

    @Test fun firstStartKeepsAiOffUnlessSaidYes() {
        var done = false
        show { FirstStartScreen(services) { done = true } }
        rule.onNodeWithText("Continue").performScrollTo().performClick()
        rule.waitUntil(5_000) { done }
        val settings = services.settings.settings.value!!
        assertFalse(settings.aiOn)
        assertTrue(settings.aiCompanies.isEmpty())
    }

    @Test fun firstStartYesAllowsTheNamedCompanies() {
        var done = false
        show { FirstStartScreen(services) { done = true } }
        rule.onNode(isToggleable()).performScrollTo().performClick()
        rule.onNodeWithText("Continue").performScrollTo().performClick()
        rule.waitUntil(5_000) { done }
        val settings = services.settings.settings.value!!
        assertTrue(settings.aiOn)
        assertEquals(services.ai.keyChoices.flatMap { it.companies }.toSet(), settings.aiCompanies)
    }

    private fun kept() = runBlocking { library.observeAll().first() }

    private fun waitFor(text: String) {
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun shot(name: String) = rule.onRoot().captureRoboImage(
        filePath = "src/test/screenshots/$name.png",
        roborazziOptions = RoborazziOptions(
            compareOptions = RoborazziOptions.CompareOptions(
                changeThreshold = 0.001f,
                imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
            ),
        ),
    )

    private fun show(content: @Composable () -> Unit) = rule.setContent {
        StashistaTheme(darkTheme = false) {
            CompositionLocalProvider(LocalAppServices provides services) { content() }
        }
    }

    private fun item(id: Long, favourite: Boolean = false) = LinkItem(
        id = id, url = "https://example.com/p/$id", canonicalKey = "k$id", title = "Saved thing $id", domain = "example.com",
        kind = LinkKind.LINK, category = LinkCategory.WEBSITE, folderPath = "Cooking", createdAt = 100 - id, updatedAt = 100 - id, favourite = favourite,
    )
}
