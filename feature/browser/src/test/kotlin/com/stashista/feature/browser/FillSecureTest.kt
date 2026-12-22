package com.stashista.feature.browser

import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.stashista.core.designsystem.StashistaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

/** Screenshots and the recent-apps picture are blocked only while Fill values are on screen. */
@RunWith(RobolectricTestRunner::class)
class FillSecureTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun secure(window: Window) = window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    @Test fun flagSecureIsSetOnlyWhileFillValuesAreShown() {
        var shown by mutableStateOf(false)
        val preview = FillPreview(
            "shop.example", "https://shop.example", "https://shop.example/", "https://shop.example/", 1,
            listOf(FillItem(0, "s", "E-mail address", "Email", "asha.rao@example.in")),
        )
        rule.setContent { StashistaTheme { if (shown) FillPreviewDialog(preview, { _, _ -> }, {}, {}) } }
        assertEquals(false, secure(rule.activity.window))

        shown = true
        rule.waitForIdle()
        assertEquals(true, secure(rule.activity.window))
        assertEquals(true, secure(ShadowDialog.getLatestDialog().window!!))

        shown = false
        rule.waitForIdle()
        assertEquals(false, secure(rule.activity.window))
    }
}
