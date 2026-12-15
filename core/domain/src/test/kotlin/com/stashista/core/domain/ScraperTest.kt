package com.stashista.core.domain

import com.stashista.core.domain.net.FetchProblem
import com.stashista.core.domain.net.LocalSites
import com.stashista.core.domain.net.page
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PARITY G01 to G04, A24 and SECURITY_PLAN 9: a real fetch against local servers, and hostile pages. */
class ScraperTest {

    private val sites = LocalSites()

    @After
    fun close() = sites.close()

    private suspend fun read(url: String): ScrapeResult {
        val outcome = Scraper(sites.client()).scrape(url)
        return assertIs<ScrapeOutcome.Read>(outcome).result
    }

    @Test
    fun readsDetailsFromJsonLdAndOpenGraph() = runTest {
        sites.http.enqueue(page(samplePage("jsonld-product.html")))
        val r = read(sites.httpUrl("/products/blue-mug"))
        assertEquals("Blue Mug - Sample Shop", r.title)
        assertEquals("A sturdy blue mug for coffee.", r.description)
        assertEquals("Sample Shop", r.siteName)
        assertEquals(sites.httpUrl("/img/mug-large.jpg"), r.imageUrl)
        assertEquals(sites.httpUrl("/touch-180.png"), r.faviconUrl) // the larger apple-touch-icon beats the 32 px icon
        assertEquals("₹1,299", r.price)
        assertFalse(r.soldOut)
        assertTrue(r.pageText.orEmpty().lines().first() == "Blue Mug") // the heading comes first
        assertTrue("Price: Rs. 1299" in r.pageText.orEmpty().lines())
    }

    @Test
    fun usesOneBrowserNameAndNeverTheFacebookCrawlerName() = runTest {
        sites.http.enqueue(page("<html><title>Photo</title></html>"))
        read(sites.httpUrl("/p/abc123/"))
        val ua = sites.http.takeRequest().headers["User-Agent"].orEmpty()
        assertTrue(ua.startsWith("Mozilla/5.0"))
        assertFalse("facebookexternalhit" in ua)
    }

    @Test
    fun aPageWithoutAnIconGetsNoOutsideIconService() = runTest {
        sites.http.enqueue(page(samplePage("article.html")))
        val r = read(sites.httpUrl("/posts/coffee"))
        assertNull(r.faviconUrl) // A24: no Google icon service; the screens draw a letter
        assertEquals(1, sites.http.requestCount) // and nothing else was asked for
    }

    @Test
    fun aBotWallIsNotUsedAsContent() = runTest {
        sites.http.enqueue(MockResponse.Builder().code(403).setHeader("Content-Type", "text/html").body(samplePage("botwall.html")).build())
        val r = read(sites.httpUrl("/products/x"))
        assertNull(r.title)
        assertNull(r.price)
        assertNull(r.pageText)
        assertEquals("https://shop.example/challenge.png", r.imageUrl) // v1.2 keeps the picture
    }

    @Test
    fun anErrorPageIsNotUsedForItsTitleOrText() = runTest {
        sites.http.enqueue(
            MockResponse.Builder().code(404).setHeader("Content-Type", "text/html")
                .body("<html><head><title>Oops, we lost it</title></head><body><h1>Oops</h1></body></html>").build(),
        )
        val r = read(sites.httpUrl("/gone"))
        assertNull(r.title)
        assertNull(r.pageText)
    }

    @Test
    fun aPdfGetsItsFileNameAsTitle() = runTest {
        sites.http.enqueue(page("%PDF-1.4", type = "application/pdf"))
        assertEquals("manual.pdf", read(sites.httpUrl("/files/manual.pdf")).title)
    }

    @Test
    fun anImageLinkIsMarkedAndNotFetched() = runTest {
        val r = read(sites.httpUrl("/pics/cat.jpg"))
        assertTrue(r.isImage)
        assertEquals(sites.httpUrl("/pics/cat.jpg"), r.imageUrl)
        assertEquals(0, sites.http.requestCount)
    }

    @Test
    fun aProblemWithTheFetchIsReturned() = runTest {
        val outcome = Scraper(sites.client()).scrape("http://private.example:${sites.http.port}/x")
        assertEquals(FetchProblem.LOCAL_ADDRESS, assertIs<ScrapeOutcome.Failed>(outcome).failed.problem)
    }

    @Test
    fun shopifyProductJsonGivesPriceCompareAtPriceAndStock() = runTest {
        sites.https.enqueue(page(samplePage("shopify-product.html")))
        sites.https.enqueue(page(samplePage("shopify-product.js"), type = "application/json"))
        val r = read(sites.httpsUrl("/products/tea-tin"))
        assertEquals("₹499", r.price)
        assertEquals("₹599", r.originalPrice)
        assertTrue(r.soldOut)
        sites.https.takeRequest()
        assertEquals("/products/tea-tin.js", sites.https.takeRequest().url.encodedPath)
    }

    @Test
    fun aHostilePageIsCleanedAndCapped() = runTest {
        sites.http.enqueue(page(samplePage("hostile.html")))
        val r = read(sites.httpUrl("/products/evil"))
        val title = assertNotNull(r.title)
        assertTrue(title.length <= 300)
        assertTrue(title.none { it == '‮' || it == '‏' || it == '\u0007' })
        assertNull(r.imageUrl?.takeIf { it.startsWith("javascript") })
        assertFalse(r.description.orEmpty().any { it == ' ' || it == '\u0001' })
        val text = r.pageText.orEmpty()
        assertTrue(text.length <= PageReader.MAX_PAGE_TEXT_CHARS)
        assertTrue(text.lines().all { it.length <= 300 })
        assertFalse("alert(1)" in text) // script text is never page text
    }

    @Test
    fun aHugePageIsReadFromItsFirstBytes() = runTest {
        val filler = "<p>filler text line</p>".repeat(150_000) // about 3.4 MB
        sites.http.enqueue(page("<html><head><title>Big</title></head><body>$filler</body></html>"))
        val r = read(sites.httpUrl("/big"))
        assertEquals("Big", r.title)
        assertTrue(r.pageText.orEmpty().length <= PageReader.MAX_PAGE_TEXT_CHARS)
    }

    @Test
    fun deeplyNestedJsonLdIsSkippedNotCrashed() {
        assertTrue(PageReader.nestsTooDeep("[".repeat(10_000)))
        assertFalse(PageReader.nestsTooDeep("""{"a":[{"b":"[[[["}]}"""))
    }
}
