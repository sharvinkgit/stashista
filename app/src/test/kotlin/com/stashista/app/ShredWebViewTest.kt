package com.stashista.app

import android.app.Application
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import com.stashista.core.model.ShredPart
import com.stashista.feature.browser.WebShredTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import java.io.File

/** Robolectric has no stand-in of its own for this one. */
@Implements(GeolocationPermissions::class)
class NoLocationAnswers {
    @Implementation fun clearAll() = Unit

    companion object {
        @JvmStatic @Implementation fun getInstance(): GeolocationPermissions = Shadow.newInstanceOf(GeolocationPermissions::class.java)
    }
}

/** Robolectric's cookies are real enough; what a real WebView leaves in its files was looked at on the emulator. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, shadows = [NoLocationAnswers::class])
class ShredWebViewTest {
    private val app = RuntimeEnvironment.getApplication()
    private val target = WebShredTarget(app)
    private val folders = listOf(File(app.dataDir, "app_webview/Default"), File(app.cacheDir, "WebView/Default"))
    private val cookies = CookieManager.getInstance()

    private fun erase() = runBlocking {
        val job = async(Dispatchers.IO) { target.erase(setOf(ShredPart.HISTORY)) }
        while (!job.isCompleted) { // it needs this thread, the main one
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        job.await()
    }

    @Test fun websiteDataGoesAtOnceAndItsFilesAtTheNextStart() {
        folders.forEach { it.mkdirs(); File(it, "file").writeText("x") }
        cookies.setCookie("https://a.example", "id=1")
        runBlocking { target.deleteLeftovers() }
        assertTrue("nothing was asked for", folders.all { it.exists() })

        erase()
        assertFalse(cookies.hasCookies())
        runBlocking { target.deleteLeftovers() } // the next start
        assertFalse(folders.any { it.exists() })

        folders.forEach { it.mkdirs() }
        runBlocking { target.deleteLeftovers() } // the start after that: new data stays
        assertTrue(folders.all { it.exists() })
    }

    @Test fun theBrowserIsNotLoadedWhenItWasNeverUsed() {
        cookies.setCookie("https://a.example", "id=1")
        erase()
        assertTrue(cookies.hasCookies())
    }
}
