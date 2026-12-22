package com.stashista.feature.browser

import android.webkit.WebView
import androidx.webkit.JavaScriptExecutionException
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewOutcomeReceiver
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** How long Fill waits for a page script before it gives up. A busy page must not keep Fill spinning. */
private const val SCRIPT_TIMEOUT_MILLIS = 10_000L

/**
 * [FillPage] over the real WebView. The address comes from the WebView, never from the page's own script.
 *
 * The Fill scripts run in a JavaScript world of their own: they see the page's fields, but the page can neither replace a function they
 * use nor see them or the values they carry (SECURITY_PLAN 8). Android gives that world only to a script that called first, so [HELLO] runs
 * in every new document and [frame] is the way back to it. The object it calls exists in that world only: pages get no bridge.
 *
 * An older WebView cannot do this. Then the scripts run in the page's own world as before, and the two steps still limit what a hostile
 * page can read to the ticked values. A page cannot bring that about: it can neither see nor stop [HELLO].
 *
 * Make it before the first page loads. Main thread only.
 */
internal class WebViewFillPage(val webView: WebView, private val state: BrowserPageState) : FillPage {
    private var frame: JavaScriptReplyProxy? = null

    init {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.JS_INJECTION_IN_FRAME_AND_WORLD)) {
            val world = WebViewCompat.getExecutionWorld(webView, "fill")
            WebViewCompat.addWebMessageListener(webView, "fillHello", ANY_PAGE, world) { _, _, _, isMainFrame, reply -> if (isMainFrame) frame = reply }
            WebViewCompat.addJavaScriptOnEvent(webView, HELLO, WebViewCompat.INJECTION_EVENT_DOCUMENT_START, ANY_PAGE, world)
        }
    }

    /** False on an old WebView, and before the first page. */
    val isolated: Boolean get() = frame != null

    override val url: String? get() = webView.url
    override val generation: Long get() = state.generation

    override suspend fun run(script: String): String? = withTimeoutOrNull(SCRIPT_TIMEOUT_MILLIS) {
        suspendCancellableCoroutine { cont ->
            val done = { answer: String? -> if (cont.isActive) cont.resume(answer) }
            val own = frame
            if (own == null) {
                webView.evaluateJavascript(script, done)
            } else {
                own.executeJavaScript(
                    script,
                    object : WebViewOutcomeReceiver<String, JavaScriptExecutionException> {
                        override fun onResult(result: String) = done(result)
                        override fun onError(error: JavaScriptExecutionException) = done(null) // also when that document is gone
                    },
                )
            }
        }
    }

    private companion object {
        const val HELLO = "fillHello.postMessage('')"
        val ANY_PAGE = setOf("*")
    }
}
