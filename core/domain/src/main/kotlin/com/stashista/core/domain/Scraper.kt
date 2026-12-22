package com.stashista.core.domain

import com.stashista.core.domain.net.FetchKind
import com.stashista.core.domain.net.FetchProblem
import com.stashista.core.domain.net.FetchResult
import com.stashista.core.domain.net.GuardedHttp
import com.stashista.core.model.PriceText
import com.stashista.core.model.TextSafety
import com.stashista.core.model.UrlSafety
import com.stashista.core.model.UrlUtils
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.Locale

/** Best-effort details of a fetched page. Every string has passed [TextSafety]; every address is a safe http(s) link. */
data class ScrapeResult(
    val finalUrl: String,
    val title: String? = null,
    val description: String? = null,
    val imageUrl: String? = null,
    /** The page's own icon; null when it names none (the screens draw a letter, PARITY A24). */
    val faviconUrl: String? = null,
    val price: String? = null,
    val soldOut: Boolean = false,
    val siteName: String? = null,
    val isImage: Boolean = false,
    /** Compact visible page text (price and stock lines first), at most 4000 characters, one line per row; null when unreadable. */
    val pageText: String? = null,
    /** MRP / list / compare-at price, only when higher than [price] (at most 10 times). */
    val originalPrice: String? = null,
    /** oEmbed author (YouTube channel name, TikTok display name). */
    val authorName: String? = null,
    /** oEmbed author_url, e.g. "https://www.youtube.com/@handle". */
    val authorUrl: String? = null,
    val brand: String? = null,
    /** Length of the page's video in seconds. */
    val durationSec: Int? = null,
)

sealed interface ScrapeOutcome {
    /** [status] is the page's HTTP status (a bot wall or rate limit is still read); null for pictures and files. */
    data class Read(val result: ScrapeResult, val status: Int? = null) : ScrapeOutcome

    /** Nothing was read. [failed] has the problem and, for a rate limit, the status (429). */
    data class Failed(val failed: FetchResult.Failed) : ScrapeOutcome
}

/**
 * Reads a page and extracts title, description, picture, icon, price and stock (PARITY G01 to G07). All requests go
 * through [GuardedHttp], so size, time, address and redirect rules are applied there. One honest browser name is used
 * for every site (PARITY G02). A non-200 page is still read, so a bot wall can be recognised and ignored (G03).
 */
class Scraper(private val http: GuardedHttp) {

    private companion object {
        const val MAX_TITLE = 300
        const val MAX_DESCRIPTION = 1_000
        const val MAX_NAME = 100
        const val MAX_BRAND = 50
        const val MAX_URL = 2_048
        const val MAX_LINE = 300
        val YOUTUBE_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")
    }

    suspend fun scrape(url: String): ScrapeOutcome {
        val target = UrlUtils.normalizeUrl(url) ?: url.trim()
        val httpUrl = target.toHttpUrlOrNull() ?: return ScrapeOutcome.Failed(FetchResult.Failed(FetchProblem.INVALID_URL))
        if (UrlUtils.isImageUrl(target)) return ScrapeOutcome.Read(imageResult(httpUrl).safe())

        val fetched = http.fetch(target, FetchKind.PAGE)
        var status: Int? = null
        val page = when (fetched) {
            is FetchResult.Failed ->
                // A PDF, video or archive: the file name is the title (v1.2). Any other problem gives no result.
                return if (fetched.problem == FetchProblem.WRONG_TYPE) {
                    ScrapeOutcome.Read(nonHtmlResult(httpUrl).safe())
                } else {
                    ScrapeOutcome.Failed(fetched)
                }
            is FetchResult.Ok -> readPage(fetched).also { status = fetched.status }
        }
        var result = page.result
        val social = UrlUtils.socialAppFor(target)
        if (social == "YouTube" && !result.isImage) result = enrichYouTube(target, result)
        if (social == "TikTok" && !result.isImage) result = enrichOEmbed("https://www.tiktok.com/oembed", target, result)
        page.shopifyJs?.let { js -> fetchJson(js.toString())?.let { result = withShopify(result, it, page) } }
        return ScrapeOutcome.Read(result.safe(), status)
    }

    private fun readPage(ok: FetchResult.Ok): Page {
        val finalUrl = ok.finalUrl.toHttpUrl()
        if (ok.body.isEmpty()) return Page(PageReader.emptyResult(finalUrl))
        val charset = ok.contentType?.toMediaTypeOrNull()?.charset()?.name()
        val doc = try {
            Jsoup.parse(ByteArrayInputStream(ok.body), charset, ok.finalUrl)
        } catch (e: IOException) {
            return Page(PageReader.emptyResult(finalUrl))
        } catch (e: IllegalArgumentException) {
            return Page(PageReader.emptyResult(finalUrl))
        }
        return PageReader.readDocument(doc, finalUrl, success = ok.status in 200..299)
    }

    private fun withShopify(result: ScrapeResult, json: JSONObject, page: Page): ScrapeResult {
        val info = PageReader.shopifyPrice(json, page.shopifyVariant, page.currency)
        return if (result.price == null) {
            result.copy(
                price = info.price,
                originalPrice = info.compareAt?.takeIf { c -> info.price != null && PriceText.isHigher(c, info.price) },
                soldOut = if (info.available != null) !info.available else result.soldOut,
            )
        } else {
            // The page had a price; only the compare-at price is taken from the JSON.
            result.copy(originalPrice = info.compareAt?.takeIf { PriceText.isHigher(it, result.price) })
        }
    }

    private fun imageResult(url: HttpUrl) = ScrapeResult(finalUrl = url.toString(), imageUrl = url.toString(), isImage = true)

    /** PDFs, videos, archives: use the file name as title. */
    private fun nonHtmlResult(url: HttpUrl): ScrapeResult {
        val fileName = url.pathSegments.lastOrNull { it.isNotBlank() }?.trim()
        return PageReader.emptyResult(url).copy(title = fileName?.takeIf { it.length in 3..120 })
    }

    /** Shop and oEmbed answers are JSON over https only (GuardedHttp). A broken or deeply nested answer is ignored. */
    private suspend fun fetchJson(url: String): JSONObject? {
        val ok = http.fetch(url, FetchKind.JSON) as? FetchResult.Ok ?: return null
        if (ok.status !in 200..299) return null
        val text = String(ok.body, Charsets.UTF_8)
        if (PageReader.nestsTooDeep(text)) return null
        return try {
            JSONTokener(text).nextValue() as? JSONObject
        } catch (e: JSONException) {
            null
        }
    }

    private suspend fun enrichYouTube(url: String, base: ScrapeResult): ScrapeResult {
        val videoId = youtubeVideoId(url)
        var result = base
        // oEmbed also names the channel (author_url), which groups videos by creator.
        result = enrichOEmbed("https://www.youtube.com/oembed", url, result)
        if (result.imageUrl == null && videoId != null) {
            result = result.copy(imageUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg")
        }
        return result
    }

    private suspend fun enrichOEmbed(endpoint: String, url: String, base: ScrapeResult): ScrapeResult {
        val oembedUrl = endpoint.toHttpUrl().newBuilder()
            .addQueryParameter("url", url)
            .addQueryParameter("format", "json")
            .build()
        val json = fetchJson(oembedUrl.toString()) ?: return base
        val title = json.optString("title").trim().takeIf { it.isNotEmpty() }
        val author = json.optString("author_name").trim().takeIf { it.isNotEmpty() }
        val thumbnail = json.optString("thumbnail_url").trim().takeIf { it.startsWith("http") }
        val authorUrl = json.optString("author_url").trim().takeIf { it.startsWith("http") }
        return base.copy(
            title = if (PageReader.isGenericTitle(base.title)) title ?: base.title else base.title,
            description = base.description ?: author?.let { "By $it" },
            imageUrl = base.imageUrl ?: thumbnail,
            siteName = base.siteName ?: json.optString("provider_name").trim().takeIf { it.isNotEmpty() },
            authorName = base.authorName ?: author,
            authorUrl = base.authorUrl ?: authorUrl,
        )
    }

    private fun youtubeVideoId(url: String): String? {
        val http = UrlUtils.parseHttpUrl(url) ?: return null
        val host = http.host.lowercase(Locale.ROOT)
        val segs = http.pathSegments.filter { it.isNotEmpty() }
        val candidate = when {
            UrlUtils.hostMatches(host, "youtu.be") -> segs.firstOrNull()
            segs.firstOrNull() == "watch" -> http.queryParameter("v")
            segs.size >= 2 && segs[0] in setOf("shorts", "embed", "live", "v", "e") -> segs[1]
            else -> http.queryParameter("v")
        } ?: return null
        return candidate.takeIf { YOUTUBE_ID_REGEX.matches(it) }
    }

    /** Everything below comes from a stranger's page: hidden characters out, lengths cut, only safe links kept. */
    private fun ScrapeResult.safe(): ScrapeResult = copy(
        finalUrl = link(finalUrl) ?: finalUrl,
        title = text(title, MAX_TITLE),
        description = text(description, MAX_DESCRIPTION),
        imageUrl = link(imageUrl),
        faviconUrl = link(faviconUrl),
        siteName = text(siteName, MAX_NAME),
        pageText = pageText?.lineSequence()?.map { TextSafety.clean(it, MAX_LINE) }?.filter { it.isNotEmpty() }
            ?.joinToString("\n")?.takeIf { it.isNotEmpty() },
        authorName = text(authorName, MAX_NAME),
        authorUrl = link(authorUrl),
        brand = text(brand, MAX_BRAND),
    )

    private fun text(value: String?, max: Int): String? = value?.let { TextSafety.clean(it, max) }?.takeIf { it.isNotEmpty() }

    private fun link(value: String?): String? =
        value?.takeIf { it.length <= MAX_URL }?.let { UrlSafety.parse(it)?.url }
}
