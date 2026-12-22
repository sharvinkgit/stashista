package com.stashista.feature.folders

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.ui.LocalAppServices
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The narrowest phone, with the largest text the app must work at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-mdpi", fontScale = 1.36f)
class FolderScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val services = FakeAppServices()

    private fun shot(name: String, dark: Boolean) {
        runBlocking {
            (services.links as FakeLinkRepository).update {
                listOf(
                    link(1, "Steel pressure cooker", "Cooking/Kitchen", LinkCategory.PRODUCT).copy(price = "₹1,499"),
                    link(2, "Idli recipe with soft batter", "Cooking/South Indian"),
                    link(3, "Brownies in one bowl", "Cooking/Desserts"),
                    link(4, "How to sharpen a knife", "Cooking", LinkCategory.SOCIAL),
                )
            }
        }
        rule.setContent {
            StashistaTheme(darkTheme = dark) {
                CompositionLocalProvider(LocalAppServices provides services) { FolderPageScreen(services, FakeAppNavigator(), "Cooking") }
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Links · 3").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test fun light() = shot("folder_page_light", false)

    @Test fun dark() = shot("folder_page_dark", true)
}
