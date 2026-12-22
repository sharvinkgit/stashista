package com.stashista.feature.browser

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.stashista.core.model.FieldType
import com.stashista.core.model.PersonalField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Needs a real WebView: a page that replaces every function the Fill scripts could use, and a normal one. Nothing is loaded from the internet. */
@RunWith(AndroidJUnit4::class)
class FillIsolatedWorldTest {
    private val details = listOf(
        PersonalField(1, "Full name", "Asha Rao", FieldType.NAME),
        PersonalField(2, "Email", "asha.rao@example.in", FieldType.EMAIL),
        PersonalField(3, "City", "Bengaluru", FieldType.CITY),
    )
    private val form = """<input name="fullName" autocomplete="name"><input type="email" name="email">
        <select name="city"><option value="">Pick</option><option value="Bengaluru">Bengaluru</option></select>"""

    /** Everything the page's own functions were given; the page also counts the events its form needs. */
    private val spies = """<script>
        var seen = [], events = 0;
        function spy(owner, name) {
          var real = owner[name];
          owner[name] = function () { seen.push(name + ':' + Array.prototype.slice.call(arguments).join()); return real.apply(this, arguments); };
        }
        spy(Object, 'getOwnPropertyDescriptor'); spy(document, 'querySelectorAll'); spy(Element.prototype, 'getAttribute');
        spy(window, 'getComputedStyle'); spy(window, 'parseFloat'); spy(window, 'String'); spy(EventTarget.prototype, 'dispatchEvent');
        spy(JSON, 'parse'); spy(JSON, 'stringify');
        document.addEventListener('input', function () { events++; }); document.addEventListener('change', function () { events++; });
        </script>"""

    private fun onPage(html: String, block: suspend (WebViewFillPage) -> Unit) = runBlocking {
        withContext(Dispatchers.Main) {
            val state = BrowserPageState(null)
            val page = WebViewFillPage(createBrowserWebView(InstrumentationRegistry.getInstrumentation().targetContext), state)
            page.webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) { state.hasPage = true }
            }
            page.webView.layout(0, 0, 1080, 1920)
            try {
                repeat(2) { // the second document must bring its own way back
                    state.hasPage = false
                    page.webView.loadDataWithBaseURL("https://shop.example/pay", "<!doctype html>$html", "text/html", "utf-8", "https://shop.example/pay")
                    withTimeout(20_000) { while (!state.hasPage) delay(50) }
                    delay(300)
                }
                block(page)
            } finally {
                destroyWebView(page.webView)
            }
        }
    }

    private suspend fun WebViewFillPage.ready(): FillPreview {
        val step = Filler.prepare(this, details)
        return (step as? FillStep.Ready)?.preview ?: throw AssertionError("$step at $url, the scan said ${run(FillScripts.SCAN)}")
    }

    private suspend fun WebViewFillPage.inPage(script: String): String {
        var answer: String? = null
        webView.evaluateJavascript(script) { answer = it }
        withTimeout(5_000) { while (answer == null) delay(20) }
        return answer!!
    }

    @Test fun aHostilePageSeesNeitherTheScriptsNorTheValuesOnTheirWay() = onPage(spies + form) { page ->
        assumeTrue("this WebView has no isolated worlds", page.isolated)
        page.inPage("seen = []; 1")
        val preview = page.ready()
        assertEquals("the scan used a function of the page", "\"\"", page.inPage("seen.join('|')"))
        assertEquals(FillStep.Filled(3), Filler.fill(page, preview))
        assertEquals("the fill used a function of the page", "\"\"", page.inPage("seen.join('|')"))
        assertEquals("\"undefined\"", page.inPage("typeof fillHello"))
        assertEquals("\"Asha Rao,asha.rao@example.in,Bengaluru\"", page.inPage("[].map.call(document.querySelectorAll('input, select'), function (e) { return e.value; }).join()"))
        assertTrue("the page must notice the change", page.inPage("events").toInt() >= 6)
        page.inPage(FillScripts.fill(preview.origin, preview.href, preview.items)) // the old way, to prove that the spies work
        assertTrue("getAttribute" in page.inPage("seen.join('|')"))
    }

    @Test fun anotherOriginInTheQuestionStopsTheFill() = onPage(form) { page ->
        val preview = page.ready()
        assertEquals("-1", page.run(FillScripts.fill("https://evil.example", preview.href, preview.items)))
        assertFalse(page.inPage("document.documentElement.innerHTML + document.getElementsByName('email')[0].value").contains("asha"))
    }
}
