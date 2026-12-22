package com.stashista.app

import android.app.LocaleManager
import android.os.Looper
import androidx.activity.ComponentActivity
import com.stashista.core.ui.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Locale
import com.stashista.core.ui.R as UiR

/** T6-15: the language switch on both sides of Android 13. */
@RunWith(RobolectricTestRunner::class)
class AppLanguageTest {
    /** [MainActivity] without the app behind it: the same `attachBaseContext` line. */
    class Screen : ComponentActivity() {
        override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(AppLanguage.wrap(base))
    }

    @Test @Config(sdk = [32], application = StashistaApplication::class)
    fun belowAndroid13TheScreensAndTheAppItselfChangeAndGoBack() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(android.content.ComponentName(app, Screen::class.java))
        val screen = Robolectric.buildActivity(Screen::class.java).setup()
        assertNull(AppLanguage.chosen(app))
        assertEquals("Settings", screen.get().getString(UiR.string.shell_settings))

        for ((tag, word) in listOf("hi" to "सेटिंग", "en" to "Settings", null to "Settings")) {
            val before = screen.get()
            AppLanguage.set(before, tag)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(tag, AppLanguage.chosen(app))
            assertEquals(word, screen.get().getString(UiR.string.shell_settings))
            assertEquals(word, app.getString(UiR.string.shell_settings)) // toasts and workers ask the app
            assertEquals(tag ?: "en", Locale.getDefault().language)
        }
    }

    @Test @Config(sdk = [34], application = android.app.Application::class)
    fun fromAndroid13TheSystemKeepsTheChoice() {
        val app = RuntimeEnvironment.getApplication()
        val system = app.getSystemService(LocaleManager::class.java)
        AppLanguage.set(app, "mr")
        assertEquals("mr", system.applicationLocales.toLanguageTags())
        assertEquals("mr", AppLanguage.chosen(app))
        AppLanguage.set(app, null)
        assertNull(AppLanguage.chosen(app))
    }
}
