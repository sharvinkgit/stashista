package com.stashista.feature.browser

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.dropbox.differ.SimpleImageComparator
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The toolbars around an empty page (the WebView draws nothing here). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h740dp-xhdpi")
class BrowserScreenshotTest {
    @get:Rule val rule = createComposeRule()

    @Test fun toolbarLight() = shot("toolbar_light", false)

    @Test fun toolbarDark() = shot("toolbar_dark", true)

    @Test fun toolbarLargeText() = shot("toolbar_large_text", false, 1.36f)

    private fun shot(name: String, dark: Boolean, textScale: Float = 1f) {
        rule.setContent {
            StashistaTheme(darkTheme = dark, textScale = textScale) {
                BrowserScreen(FakeAppServices(), FakeAppNavigator(), "https://shop.example/cooker")
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = "src/test/screenshots/browser_$name.png",
            roborazziOptions = RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(
                    changeThreshold = 0.001f,
                    imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
                ),
            ),
        )
    }
}
