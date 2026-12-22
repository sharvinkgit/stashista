package com.stashista.core.domain

import com.stashista.core.domain.net.page
import com.stashista.core.model.LinkKind
import com.stashista.core.model.Outcome
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveSource
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** REDESIGN 4.6: one look at the page fills the Add sheet, and the save uses the same read. */
class PeekTest {
    private val html = """
        <html><head><meta property="og:title" content="Cotton saree">
        <script type="application/ld+json">{"@type":"Product","name":"Cotton saree","brand":{"@id":"#b","name":"${"Loom ".repeat(30)}"},
        "offers":{"price":"999","priceCurrency":"INR"}}</script>
        <meta itemprop="duration" content="PT1M30S"></head><body></body></html>
    """.trimIndent()

    @Test
    fun peekFindsBrandAndLengthAndTheSaveDoesNotReadAgain() = runBlocking<Unit> { // real time: peek has a time limit
        val env = SaveEnv()
        env.sites.http.enqueue(page(html))
        val url = env.sites.httpUrl("/products/cotton-saree")

        val peek = (env.pipeline.peek(url) as Outcome.Ok).value
        assertEquals("Cotton saree", peek.title)
        assertEquals("₹999", peek.price)
        assertEquals(90, peek.durationSec)
        assertTrue(peek.brand!!.startsWith("Loom") && peek.brand!!.length <= 50)

        env.pipeline.submit(SaveRequest(url, SaveSource.ADD_DIALOG))
        env.pipeline.runQueue()

        val link = env.repo.all.value.single()
        assertEquals(peek.brand, link.brand)
        assertEquals(90, link.durationSec)
        assertEquals(1, env.sites.http.requestCount)
        env.close()
    }

    @Test
    fun lengthsFromAPageAreBounded() {
        assertEquals(213, PageReader.seconds("213"))
        assertEquals(3_723, PageReader.seconds("PT1H2M3S"))
        assertNull(PageReader.seconds("999999999"))
        assertNull(PageReader.seconds("soon"))
    }

    @Test
    fun aMapLinkIsKeptAsAPlaceOverHttps() = runTest {
        val env = SaveEnv()
        val url = "http://www.google.com/maps/place/Shaniwar+Wada"

        env.pipeline.submit(SaveRequest(url, SaveSource.SHARE))

        assertEquals("https://www.google.com/maps/place/Shaniwar+Wada", env.pending.next(emptySet())!!.url)
        val link = LinkDetails.fresh(env.pending.next(emptySet())!!.url, null, null, null, 1)
        assertEquals(LinkKind.MAP to "Maps", link.kind to link.folderPath)
        assertEquals("Shaniwar Wada", link.title)
        env.close()
    }
}
