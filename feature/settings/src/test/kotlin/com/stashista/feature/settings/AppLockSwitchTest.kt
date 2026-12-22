package com.stashista.feature.settings

import android.app.Activity
import android.app.KeyguardManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeSettingsRepository
import com.stashista.core.ui.LocalAppServices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** SECURITY_PLAN 6.2: app lock changes only after the phone's own check. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h2400dp")
class AppLockSwitchTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val settings = FakeSettingsRepository()
    private val services = FakeAppServices(settings = settings)
    private val on get() = settings.settings.value!!.appLock

    private fun show(secure: Boolean) {
        shadowOf(rule.activity.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(secure)
        rule.setContent {
            StashistaTheme {
                CompositionLocalProvider(LocalAppServices provides services) { SettingsScreen(services, FakeAppNavigator(), appLockReady = true) }
            }
        }
    }

    private fun tapAndAnswer(result: Int) {
        rule.onNodeWithText("App lock").performScrollTo().performClick()
        rule.waitForIdle()
        val asked = shadowOf(rule.activity).nextStartedActivityForResult
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(asked.intent, result, null) }
        rule.waitForIdle()
    }

    @Test fun onAndOffBothNeedAPassedCheck() {
        show(secure = true)
        tapAndAnswer(Activity.RESULT_CANCELED)
        assertEquals(false, on)
        tapAndAnswer(Activity.RESULT_OK)
        assertEquals(true, on)
        tapAndAnswer(Activity.RESULT_CANCELED)
        assertEquals(true, on)
        tapAndAnswer(Activity.RESULT_OK)
        assertEquals(false, on)
    }

    @Test fun withoutAScreenLockItStaysOffAndSaysWhatToDo() {
        show(secure = false)
        rule.onNodeWithText("App lock").performScrollTo().performClick()
        rule.onNodeWithText("First set a PIN", substring = true).assertExists()
        assertNull(shadowOf(rule.activity).nextStartedActivityForResult)
        assertEquals(false, on)
    }
}
