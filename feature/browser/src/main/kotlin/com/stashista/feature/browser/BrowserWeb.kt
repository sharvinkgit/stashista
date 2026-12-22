package com.stashista.feature.browser

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.os.StrictMode
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewDatabase
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.stashista.core.model.ShredPart
import com.stashista.core.model.ShredTarget
import com.stashista.core.model.TextSafety
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File

/** What the page shows, written by the WebView clients (v1.2 `BrowserPageState`, PLAN 4.9). */
@Stable
internal class BrowserPageState(initialUrl: String?) {
    var url by mutableStateOf(initialUrl.orEmpty())
    var title by mutableStateOf("")
    var progress by mutableIntStateOf(0)
    var loading by mutableStateOf(false)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)

    /** False while the start page is shown (nothing loaded yet). */
    var hasPage by mutableStateOf(initialUrl != null)

    /** Goes up on every page start and history change; Fill compares it before and after each step. */
    var generation by mutableLongStateOf(0L)

    val isHttps: Boolean get() = url.startsWith("https://", ignoreCase = true)
    val isHttp: Boolean get() = url.startsWith("http://", ignoreCase = true)
    val isWebUrl: Boolean get() = isHttps || isHttp
}

/** Page titles are untrusted text: no hidden or direction-changing characters, at most this long. */
internal const val TITLE_MAX = 300

internal fun cleanTitle(title: String?): String = TextSafety.clean(title, TITLE_MAX)

/**
 * The browser's WebView settings (SECURITY_PLAN 8, PARITY K07). JavaScript and DOM storage are on because sites need
 * them. No file or content access, no mixed content, no windows without a tap, video needs a tap, Safe Browsing on,
 * no location, third-party cookies off. There is no JavaScript bridge: `addJavascriptInterface` is banned by a build
 * check.
 */
@SuppressLint("SetJavaScriptEnabled")
internal fun applyBrowserSettings(webView: WebView) {
    with(webView.settings) {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        @Suppress("DEPRECATION")
        allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        allowUniversalAccessFromFileURLs = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
        mediaPlaybackRequiresUserGesture = true
        setGeolocationEnabled(false)
        safeBrowsingEnabled = true
        builtInZoomControls = true
        displayZoomControls = false
        setSupportZoom(true)
        useWideViewPort = true
        loadWithOverviewMode = true
    }
    CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(webView, false)
    }
}

/**
 * Page events into [state] and the screen. Certificate errors are never overridden: `onReceivedSslError` keeps the
 * platform's answer, which cancels the load. A crashed page closes instead of taking the app with it.
 */
internal class BrowserWebClient(
    private val state: BrowserPageState,
    private val ownPackage: String,
    private val onPageLoaded: (url: String, title: String) -> Unit,
    private val onAskExternal: (ExternalTarget) -> Unit,
    private val onLoadInstead: (String) -> Unit,
    private val onCrashed: () -> Unit,
) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val url = request.url?.toString() ?: return true
        return when (val decision = NavigationPolicy.decide(url, request.isForMainFrame, request.hasGesture(), ownPackage)) {
            Navigation.Load -> false
            Navigation.Block -> true
            is Navigation.LoadInstead -> true.also { onLoadInstead(decision.url) }
            is Navigation.Ask -> true.also { onAskExternal(decision.target) }
        }
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        if (!url.isNullOrBlank() && url != "about:blank") state.url = url
        state.title = ""
        state.loading = true
        state.generation++
        sync(view)
    }

    override fun onPageFinished(view: WebView, url: String?) {
        state.loading = false
        state.progress = 100
        val finalUrl = url?.takeIf { it.isNotBlank() && it != "about:blank" }
        if (finalUrl != null) state.url = finalUrl
        val title = cleanTitle(view.title).takeIf { it.isNotBlank() && it != finalUrl }
        if (title != null) state.title = title
        sync(view)
        if (finalUrl != null && state.isWebUrl) onPageLoaded(finalUrl, title.orEmpty())
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
        if (!url.isNullOrBlank() && url != "about:blank") state.url = url
        state.generation++
        sync(view)
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail?): Boolean {
        onCrashed()
        return true
    }

    private fun sync(view: WebView) {
        state.canGoBack = view.canGoBack()
        state.canGoForward = view.canGoForward()
    }
}

/** Progress, title and file pickers. Camera, microphone and location are refused; pages do not write to the phone log. */
internal class BrowserChromeClient(
    private val state: BrowserPageState,
    private val onFileChooser: (ValueCallback<Array<Uri>>, FileChooserParams) -> Boolean,
) : WebChromeClient() {

    override fun onProgressChanged(view: WebView, newProgress: Int) {
        state.progress = newProgress
        state.loading = newProgress < 100
        if (newProgress >= 100) {
            state.canGoBack = view.canGoBack()
            state.canGoForward = view.canGoForward()
        }
    }

    override fun onReceivedTitle(view: WebView, title: String?) {
        val clean = cleanTitle(title)
        if (clean.isNotBlank() && clean != view.url) state.title = clean
    }

    override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean =
        onFileChooser(callback, params)

    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true

    override fun onPermissionRequest(request: PermissionRequest) = request.deny()

    override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
        callback?.invoke(origin, false, false)
    }

    override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean = false
}

/**
 * What a page's file field gets: only files of other apps. The app that answered the picker is not trusted either: it could name our own
 * database (`file:`) or a kept file, which this process may read, and the page would then upload it (threat T5).
 */
internal fun filesForPage(context: Context, picked: Array<Uri>?): Array<Uri>? = picked?.filter { uri ->
    val owner = uri.authority?.substringAfterLast('@').orEmpty() // "0@authority" names a user
    uri.scheme == ContentResolver.SCHEME_CONTENT && owner.isNotEmpty() && !owner.startsWith(context.packageName) &&
        context.packageManager.resolveContentProvider(owner, 0)?.packageName != context.packageName
}?.toTypedArray()?.takeIf { it.isNotEmpty() }

@SuppressLint("ClickableViewAccessibility")
internal fun createBrowserWebView(context: Context): WebView = WebView(context).apply {
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    applyBrowserSettings(this)
}

internal fun destroyWebView(view: WebView) {
    view.stopLoading()
    view.setDownloadListener(null)
    view.webChromeClient = null
    view.destroy()
}

/**
 * Clear history also removes what websites stored here (SECURITY_PLAN 12, 6.4): cookies, site storage, cache, saved
 * HTTP logins and location answers. This signs the user out of websites; the question says so. Call it on the main thread.
 */
internal fun clearWebData(context: Context, webView: WebView?) {
    CookieManager.getInstance().removeAllCookies(null)
    CookieManager.getInstance().flush()
    WebStorage.getInstance().deleteAllData()
    GeolocationPermissions.getInstance().clearAll()
    webView?.clearCache(true)
    webView?.clearFormData()
    val rules = StrictMode.allowThreadDiskWrites() // one small table; Android clears it on this thread, whoever asks
    WebViewDatabase.getInstance(context).clearHttpAuthUsernamePassword()
    StrictMode.setThreadPolicy(rules)
}

/**
 * Website data, for a shred (SECURITY_PLAN 6.4). A running WebView cannot let go of its files, so they go in two steps:
 * [erase] clears through its own functions, and [deleteLeftovers] removes the files at the next start.
 */
class WebShredTarget(context: Context) : ShredTarget {
    private val app = context.applicationContext
    override val parts = setOf(ShredPart.HISTORY)

    override suspend fun stop() = Unit

    override suspend fun erase(parts: Set<ShredPart>) {
        val used = withContext(Dispatchers.IO) { folders().isNotEmpty().also { if (it) marker().createNewFile() } }
        if (!used) return // asking for the cookies alone would load a WebView
        withContext(Dispatchers.Main) {
            val cookiesGone = CompletableDeferred<Unit>()
            CookieManager.getInstance().removeAllCookies { cookiesGone.complete(Unit) }
            withTimeout(5_000) { cookiesGone.await() } // the start of the app may be waiting for this
            val view = WebView(app) // the cache of all WebViews can only be cleared through one
            clearWebData(app, view)
            view.destroy()
        }
    }

    override suspend fun resume() = Unit

    /** At start, before any WebView. */
    suspend fun deleteLeftovers() = withContext(Dispatchers.IO) {
        if (marker().exists() && folders().count { !it.deleteRecursively() } == 0) marker().delete()
    }

    private fun marker() = File(app.noBackupFilesDir, "web.leftovers")

    private fun folders(): List<File> =
        app.dataDir.listFiles { f -> f.name.startsWith("app_webview") }.orEmpty().toList() +
            app.cacheDir.listFiles { f -> f.name == "WebView" || f.name == "org.chromium.android_webview" }.orEmpty()
}
