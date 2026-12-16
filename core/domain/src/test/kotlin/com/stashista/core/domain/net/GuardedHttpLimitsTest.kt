package com.stashista.core.domain.net

import com.stashista.core.model.Failure
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import okhttp3.Request
import okio.Buffer
import okio.GzipSink
import okio.buffer
import org.junit.After
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** SECURITY_PLAN 9.2 and 9.3: redirects, plain http, sizes counted after gzip, time, content types, headers. */
class GuardedHttpLimitsTest {

    private val sites = LocalSites()

    @After
    fun close() = sites.close()

    private fun gzipBomb(unpackedBytes: Long, type: String): MockResponse {
        val packed = Buffer()
        GzipSink(packed).buffer().use { sink ->
            val zeros = ByteArray(64 * 1024)
            var left = unpackedBytes
            while (left > 0) {
                val n = minOf(left, zeros.size.toLong()).toInt()
                sink.write(zeros, 0, n)
                left -= n
            }
        }
        return MockResponse.Builder().code(200)
            .setHeader("Content-Type", type)
            .setHeader("Content-Encoding", "gzip")
            .body(packed)
            .build()
    }

    @Test
    fun gzipBombIsCutAtTheCapCountedAfterUnpacking() = runTest {
        val client = sites.client()
        val unpacked = 200L * 1024 * 1024 // 200 MB from about 200 KB on the wire

        sites.https.enqueue(gzipBomb(unpacked, "application/json")) // shop JSON is https only
        val json = assertIs<FetchResult.Failed>(client.fetch(sites.httpsUrl("/products.json"), FetchKind.JSON))
        assertEquals(FetchProblem.TOO_BIG, json.problem)
        assertEquals(Failure.SITE_BLOCKED, json.failure)

        sites.http.enqueue(gzipBomb(unpacked, "image/png"))
        val image = assertIs<FetchResult.Failed>(client.fetch(sites.httpUrl("/a.png"), FetchKind.IMAGE))
        assertEquals(FetchProblem.TOO_BIG, image.problem)

        // A page keeps its first 2 MB, as v1.2 kept its first 1.5 MB (G01): titles and prices sit near the top.
        sites.http.enqueue(gzipBomb(unpacked, "text/html"))
        val page = assertIs<FetchResult.Ok>(client.fetch(sites.httpUrl("/"), FetchKind.PAGE))
        assertEquals(FetchKind.PAGE.maxBytes, page.body.size.toLong())
        assertTrue(page.truncated)
    }

    @Test
    fun tooBigIsRefusedAndExactlyTheCapIsAccepted() = runTest {
        val client = sites.client()
        val cap = FetchKind.IMAGE.maxBytes
        sites.http.enqueue(MockResponse.Builder().code(200).setHeader("Content-Type", "image/jpeg").body(Buffer().write(ByteArray(cap.toInt() + 1))).build())
        assertEquals(FetchProblem.TOO_BIG, assertIs<FetchResult.Failed>(client.fetch(sites.httpUrl("/big.jpg"), FetchKind.IMAGE)).problem)

        sites.http.enqueue(MockResponse.Builder().code(200).setHeader("Content-Type", "image/jpeg").body(Buffer().write(ByteArray(cap.toInt()))).build())
        val ok = assertIs<FetchResult.Ok>(client.fetch(sites.httpUrl("/fits.jpg"), FetchKind.IMAGE))
        assertEquals(cap, ok.body.size.toLong())
        assertFalse(ok.truncated)

        // A lying chunked body without Content-Length is cut while reading too.
        sites.https.enqueue(MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").chunkedBody(Buffer().write(ByteArray(FetchKind.JSON.maxBytes.toInt() + 10)), 64 * 1024).build())
        assertEquals(FetchProblem.TOO_BIG, assertIs<FetchResult.Failed>(client.fetch(sites.httpsUrl("/x.json"), FetchKind.JSON)).problem)
    }

    @Test
    fun aSlowServerIsStoppedByTheTotalTime() = runTest {
        val client = sites.client(timeoutMillis = { 1_000 })
        // Each byte comes quickly enough for a per-read timeout, but the whole body would take 100 s.
        sites.http.enqueue(page("x".repeat(1_000)).newBuilder().throttleBody(1, 100, TimeUnit.MILLISECONDS).build())
        val started = System.nanoTime()
        val slow = assertIs<FetchResult.Failed>(client.fetch(sites.httpUrl("/slow"), FetchKind.PAGE))
        assertEquals(FetchProblem.TIMEOUT, slow.problem)
        assertEquals(Failure.TIMEOUT, slow.failure)

        sites.http.enqueue(page().newBuilder().headersDelay(30, TimeUnit.SECONDS).build())
        assertEquals(FetchProblem.TIMEOUT, assertIs<FetchResult.Failed>(client.fetch(sites.httpUrl("/silent"), FetchKind.PAGE)).problem)
        assertTrue(System.nanoTime() - started < TimeUnit.SECONDS.toNanos(8), "took too long")
    }

    @Test
    fun fiveRedirectsAreFollowedAndTheSixthIsNot() = runTest {
        val client = sites.client()
        repeat(5) { sites.http.enqueue(redirect("/hop$it", code = listOf(301, 302, 303, 307, 308)[it])) }
        sites.http.enqueue(page())
        val ok = assertIs<FetchResult.Ok>(client.fetch(sites.httpUrl("/start"), FetchKind.PAGE))
        assertTrue(ok.finalUrl.endsWith("/hop4"))
        assertEquals(6, sites.http.requestCount)

        repeat(6) { sites.http.enqueue(redirect("/again$it")) }
        sites.http.enqueue(page())
        val failed = assertIs<FetchResult.Failed>(client.fetch(sites.httpUrl("/start"), FetchKind.PAGE))
        assertEquals(FetchProblem.TOO_MANY_REDIRECTS, failed.problem)
        assertEquals(12, sites.http.requestCount) // the page after the sixth redirect was never asked for
    }

    @Test
    fun httpsNeverRedirectsToHttp() = runTest {
        val client = sites.client()
        sites.https.enqueue(redirect(sites.httpUrl("/downgraded")))
        val failed = assertIs<FetchResult.Failed>(client.fetch(sites.httpsUrl("/secure"), FetchKind.PAGE))
        assertEquals(FetchProblem.INSECURE_REDIRECT, failed.problem)
        assertEquals(0, sites.http.requestCount)
    }

    @Test
    fun savedHttpLinksTryHttpsFirst() = runTest {
        val client = sites.client(httpsPort = { sites.https.port })
        sites.https.enqueue(page("<title>secure</title>"))
        val ok = assertIs<FetchResult.Ok>(client.fetch(sites.httpUrl("/item"), FetchKind.PAGE))
        assertTrue(ok.finalUrl.startsWith("https://"))
        assertEquals("/item", sites.https.takeRequest().url.encodedPath)
        assertEquals(0, sites.http.requestCount)
    }

    @Test
    fun pagesAndPicturesFallBackToHttpButJsonDoesNot() = runTest {
        val client = sites.client() // nothing listens on the https port
        sites.http.enqueue(page("<title>old shop</title>"))
        val ok = assertIs<FetchResult.Ok>(client.fetch(sites.httpUrl("/old"), FetchKind.PAGE))
        assertTrue(ok.finalUrl.startsWith("http://"))
        assertEquals("<title>old shop</title>", ok.body.decodeToString())

        sites.http.enqueue(page("img", type = "image/png"))
        assertIs<FetchResult.Ok>(client.fetch(sites.httpUrl("/a.png"), FetchKind.IMAGE))

        val json = assertIs<FetchResult.Failed>(client.fetch(sites.httpUrl("/products.json"), FetchKind.JSON))
        assertEquals(Failure.OFFLINE, json.failure)
        assertEquals(2, sites.http.requestCount) // JSON never went over plain http
    }

    @Test
    fun onlyTheContentTypesOfEachKindAreRead() = runTest {
        val client = sites.client()
        val cases = listOf(
            FetchKind.PAGE to "image/png",
            FetchKind.PAGE to "application/octet-stream",
            FetchKind.PAGE to "text/plain",
            FetchKind.JSON to "text/html",
            FetchKind.IMAGE to "image/svg+xml",
            FetchKind.IMAGE to "text/html",
            FetchKind.IMAGE to "application/pdf",
        )
        cases.forEach { (kind, type) ->
            sites.https.enqueue(page("<svg onload=alert(1)>", type = type))
            val failed = assertIs<FetchResult.Failed>(client.fetch(sites.httpsUrl("/thing"), kind), "$kind $type")
            assertEquals(FetchProblem.WRONG_TYPE, failed.problem, "$kind $type")
        }
        listOf(
            FetchKind.PAGE to "application/xhtml+xml",
            FetchKind.JSON to "application/json; charset=utf-8",
            FetchKind.JSON to "application/javascript", // Shopify /products/x.js is JSON with this type; never run
            FetchKind.IMAGE to "image/webp",
        ).forEach { (kind, type) ->
            sites.https.enqueue(page("{}", type = type))
            assertIs<FetchResult.Ok>(client.fetch(sites.httpsUrl("/thing"), kind), "$kind $type")
        }
    }

    @Test
    fun noCookiesNoRefererAndAnHonestBrowserName() = runTest {
        val client = sites.client()
        sites.http.enqueue(redirect("/next").newBuilder().setHeader("Set-Cookie", "session=secret; Path=/").build())
        sites.http.enqueue(page())
        assertIs<FetchResult.Ok>(client.fetch(sites.httpUrl("/first"), FetchKind.PAGE))
        sites.http.takeRequest()
        val second = sites.http.takeRequest()
        assertNull(second.headers["Cookie"])
        assertNull(second.headers["Referer"])
        assertEquals(GuardedHttp.USER_AGENT, second.headers["User-Agent"])
        assertFalse(GuardedHttp.USER_AGENT.contains("facebookexternalhit", ignoreCase = true))
        assertFalse(GuardedHttp.USER_AGENT.contains("bot", ignoreCase = true))
    }

    @Test
    fun errorStatusesAreValuesWithTheirCodeForTheThrottle() = runTest {
        val client = sites.client()
        sites.https.enqueue(MockResponse.Builder().code(429).setHeader("Content-Type", "application/json").body("{}").build())
        val limited = assertIs<FetchResult.Failed>(client.fetch(sites.httpsUrl("/p.json"), FetchKind.JSON))
        assertEquals(FetchProblem.HTTP_STATUS, limited.problem)
        assertEquals(429, limited.status)

        // A blocked page is still read, so the scraper can tell a bot wall from content (G03).
        sites.http.enqueue(page("<title>Just a moment</title>").newBuilder().code(403).build())
        val wall = assertIs<FetchResult.Ok>(client.fetch(sites.httpUrl("/"), FetchKind.PAGE))
        assertEquals(403, wall.status)
    }

    @Test
    fun badInputBecomesAValueNotAnException() = runTest {
        val client = sites.client()
        listOf("", "not a link", "javascript:alert(1)", "file:///etc/passwd", "ftp://shop.example/", "http://user:pw@shop.example/", "http://exa mple.com/")
            .forEach { url ->
                val failed = assertIs<FetchResult.Failed>(client.fetch(url, FetchKind.PAGE), url)
                assertEquals(Failure.INVALID_LINK, failed.failure, url)
            }
        assertEquals(emptyList(), sites.dns.asked)
    }

    @Test
    fun theCoilCallFactoryKeepsTheSameRules() {
        val factory = sites.client().imageCallFactory()
        fun get(url: String) = factory.newCall(Request.Builder().url(url).header("Referer", "https://private.example/secret").build())

        sites.http.enqueue(page("png", type = "image/png"))
        get(sites.httpUrl("/ok.png")).execute().use { assertContentEquals("png".encodeToByteArray(), it.body.bytes()) }
        assertNull(sites.http.takeRequest().headers["Referer"])

        sites.http.enqueue(redirect("http://169.254.169.254/"))
        assertEquals(FetchProblem.LOCAL_ADDRESS, assertFailsWith<GuardedHttpException> { get(sites.httpUrl("/r.png")).execute() }.problem)

        sites.http.enqueue(page("<svg/>", type = "image/svg+xml"))
        assertEquals(FetchProblem.WRONG_TYPE, assertFailsWith<GuardedHttpException> { get(sites.httpUrl("/a.svg")).execute() }.problem)

        sites.http.enqueue(gzipBomb(64L * 1024 * 1024, "image/png"))
        get(sites.httpUrl("/bomb.png")).execute().use { response ->
            val e = assertFailsWith<IOException> { response.body.bytes() }
            assertEquals(FetchProblem.TOO_BIG, assertIs<GuardedHttpException>(e).problem)
        }

        assertEquals(FetchProblem.LOCAL_ADDRESS, assertFailsWith<GuardedHttpException> { get("http://[::1]/a.png").execute() }.problem)
    }
}
