package com.stashista.feature.browser

import android.net.Uri
import android.net.http.SslError
import android.os.Looper
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.lifecycle.SavedStateHandle
import com.stashista.core.model.fake.FakeAppServices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** The WebView settings and page rules of SECURITY_PLAN 8 (PARITY K07). */
@RunWith(RobolectricTestRunner::class)
class BrowserSettingsTest {
    private val own = "com.stashista.app"
    private fun webView() = createBrowserWebView(RuntimeEnvironment.getApplication())

    @Test fun settingsMatchTheSecurityPlan_k07() {
        val view = webView()
        val s = view.settings
        assertTrue(s.javaScriptEnabled)
        assertTrue(s.domStorageEnabled)
        assertFalse(s.allowFileAccess)
        assertFalse(s.allowContentAccess)
        @Suppress("DEPRECATION")
        assertFalse(s.allowFileAccessFromFileURLs)
        @Suppress("DEPRECATION")
        assertFalse(s.allowUniversalAccessFromFileURLs)
        assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW, s.mixedContentMode)
        assertFalse(s.javaScriptCanOpenWindowsAutomatically)
        assertFalse(s.supportMultipleWindows())
        assertTrue(s.mediaPlaybackRequiresUserGesture)
        // Safe Browsing is set too, but Robolectric's WebSettings does not keep that flag: checked on a phone (PARITY K07).
        assertFalse(CookieManager.getInstance().acceptThirdPartyCookies(view))
    }

    @Test fun onlyWebPagesLoad_andLocalOrScriptAddressesAreBlocked() {
        listOf("https://shop.example/", "http://old.example/", "about:blank").forEach {
            assertEquals(it, Navigation.Load, NavigationPolicy.decide(it, isMainFrame = true, hasGesture = false, ownPackage = own))
        }
        listOf(
            "javascript:alert(document.cookie)", "file:///sdcard/a.html", "content://com.stashista.app.files/x",
            "data:text/html,<h1>Bank login</h1>", "stashista://l/1abcz", "about:config", "", "%%%",
        ).forEach { url ->
            listOf(true, false).forEach { gesture ->
                assertEquals("$url gesture=$gesture", Navigation.Block, NavigationPolicy.decide(url, isMainFrame = true, hasGesture = gesture, ownPackage = own))
            }
        }
        // data: inside a frame is part of the page; only a top-level data: page is refused.
        assertEquals(Navigation.Load, NavigationPolicy.decide("data:image/png,x", isMainFrame = false, hasGesture = false, ownPackage = own))
    }

    @Test fun certificateErrorsAreNeverOverridden() {
        // The platform's onReceivedSslError cancels the load. Our client must not replace it.
        val method = BrowserWebClient::class.java.getMethod("onReceivedSslError", WebView::class.java, SslErrorHandler::class.java, SslError::class.java)
        assertEquals(WebViewClient::class.java, method.declaringClass)
    }

    @Test fun pagesGetNoCameraMicrophoneLocationOrPopUps_andDoNotWriteToTheLog() {
        val client = BrowserChromeClient(BrowserPageState(null)) { _, _ -> false }
        var denied = false
        var granted = false
        val request = object : PermissionRequest() {
            override fun getOrigin() = android.net.Uri.parse("https://evil.example")
            override fun getResources() = arrayOf(RESOURCE_VIDEO_CAPTURE, RESOURCE_AUDIO_CAPTURE)
            override fun grant(resources: Array<out String>?) { granted = true }
            override fun deny() { denied = true }
        }
        client.onPermissionRequest(request)
        assertTrue(denied)
        assertFalse(granted)

        var allowed: Boolean? = null
        client.onGeolocationPermissionsShowPrompt("https://evil.example", GeolocationPermissions.Callback { _, allow, retain -> allowed = allow || retain })
        assertEquals(false, allowed)

        assertTrue(client.onConsoleMessage(ConsoleMessage("Asha secret", "https://evil.example/x.js", 1, ConsoleMessage.MessageLevel.LOG)))
        assertFalse(client.onCreateWindow(webView(), false, true, null))
    }

    @Test fun pageTitlesAreCleaned() {
        val state = BrowserPageState("https://shop.example/")
        val client = BrowserChromeClient(state) { _, _ -> false }
        client.onReceivedTitle(webView(), "‮lagap‬ Shop\u0000 " + "x".repeat(1_000))
        assertFalse(state.title.any { it == '‮' || it == '‬' || it == '\u0000' })
        assertEquals(TITLE_MAX, state.title.length)
    }

    @Test fun everyNavigationMovesThePageOn_soFillCanNoticeIt() {
        val state = BrowserPageState("https://shop.example/")
        val client = BrowserWebClient(state, own, { _, _ -> }, {}, {}, {})
        val view = webView()
        val before = state.generation
        client.onPageStarted(view, "https://shop.example/next", null)
        client.doUpdateVisitedHistory(view, "https://shop.example/next#2", false)
        assertEquals(before + 2, state.generation)
        assertEquals("https://shop.example/next#2", state.url)
    }

    @Test fun theStartAddressMustPassUrlSafety() {
        val services = FakeAppServices()
        listOf("javascript:alert(1)", "file:///sdcard/x", "https://google.com@evil.example/", "intent://x#Intent;end", "content://a/b").forEach {
            assertNull(it, BrowserViewModel(services, SavedStateHandle(), initialUrl = it).startUrl)
        }
        assertEquals("https://shop.example/a", BrowserViewModel(services, SavedStateHandle(), initialUrl = "https://shop.example/a").startUrl)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun typedTextNeverLoadsAScriptOrFile_k02() {
        listOf("javascript:alert(1)", "file:///sdcard/a.html", "intent://x#Intent;end", "data:text/html,hi").forEach {
            assertTrue(it, AddressInput.resolve(it)!!.startsWith("https://duckduckgo.com/?q="))
        }
        assertEquals("https://shop.example/", AddressInput.resolve("shop.example"))
        assertEquals("https://shop.example/a?b=1", AddressInput.resolve("  https://shop.example/a?b=1 "))
        assertEquals("https://duckduckgo.com/?q=pressure+cooker", AddressInput.resolve("pressure cooker"))
        assertNull(AddressInput.resolve("   "))
    }

    @Test fun aPickerCannotHandOurOwnFilesToAPage() {
        val app = RuntimeEnvironment.getApplication()
        val photo = Uri.parse("content://com.gallery.files/7")
        val ours = listOf(
            "file://${app.dataDir}/databases/stashista.db", "content://${app.packageName}.kept/saved/1/a.pdf", "content://0@${app.packageName}.files/out/x",
            "content://", "android.resource://${app.packageName}/1",
        ).map(Uri::parse)
        assertEquals(listOf(photo), filesForPage(app, (ours + photo).toTypedArray())?.toList())
        assertNull(filesForPage(app, ours.toTypedArray()))
        assertNull(filesForPage(app, null)) // cancelled
    }

    /** Robolectric has no isolated worlds, like an old WebView: Fill still works, in the page's own world. */
    @Test fun anOldWebViewStillFills() {
        val page = WebViewFillPage(webView(), BrowserPageState("https://shop.example/"))
        assertFalse(page.isolated)
        val job = MainScope().launch(Dispatchers.Unconfined) { page.run(FillScripts.SCAN) }
        assertEquals(FillScripts.SCAN, shadowOf(page.webView).lastEvaluatedJavascript)
        job.cancel()
    }
}
