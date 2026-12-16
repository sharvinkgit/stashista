package com.stashista.core.domain

import com.stashista.core.domain.net.AddressPolicy
import com.stashista.core.model.UrlSafety
import com.stashista.core.model.UrlUtils
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import java.util.Locale

/**
 * The web links a creator put on their public profile page (PHASE4_DESIGN 8). Pure: it reads the page that the refresh
 * already fetched, nothing more. The page is untrusted: every link must pass [UrlSafety.parse], at most [MAX] are kept.
 */
object BioLinks {
    const val MAX = 30
    private const val MAX_SCAN = 600_000
    private const val MAX_LD_JSON = 100_000
    private const val MAX_JSON_DEPTH = 8
    private const val YT_WINDOW = 1_500

    /** Link-in-bio services: their page is read once to find the real links (and is not a creator site itself). */
    val LINK_IN_BIO_HOSTS = setOf("linktr.ee", "beacons.ai", "lnk.bio", "bio.link", "campsite.bio", "taplink.cc", "solo.to")

    fun isLinkInBio(url: String): Boolean = UrlUtils.hostOf(url)?.let { h -> LINK_IN_BIO_HOSTS.any { UrlUtils.hostMatches(h, it) } } == true

    private val INSTAGRAM_EXTERNAL = Regex(""""external_url"\s*:\s*"([^"]{1,2048})"""")
    private val YT_MARKER = Regex("""channelExternalLinkViewModel|"primaryLinks"|"links"\s*:\s*\[""")
    private val JSON_URL = Regex(""""(?:url|content)"\s*:\s*"([^"]{1,2048})"""")

    fun from(platform: String, html: String, pageUrl: String): List<String> {
        val text = html.take(MAX_SCAN)
        val found = LinkedHashSet<String>()
        val doc = Jsoup.parse(text, pageUrl)
        sameAs(doc).forEach { found += it }
        when (platform) {
            "Instagram", "Threads" -> INSTAGRAM_EXTERNAL.findAll(text).forEach { found += unescape(it.groupValues[1]) }
            "YouTube" -> youtube(text).forEach { found += it }
        }
        doc.select("[itemprop=description] a[href], [class*=description] a[href], [class*=bio] a[href]").forEach { found += it.absUrl("href") }
        return clean(found, pageUrl)
    }

    /** Every `<a href>` of a link-in-bio page, in page order. */
    fun fromLinkInBio(html: String, pageUrl: String): List<String> =
        clean(Jsoup.parse(html.take(MAX_SCAN), pageUrl).select("a[href]").map { it.absUrl("href") }, pageUrl)

    private fun clean(raw: Collection<String>, pageUrl: String): List<String> {
        val out = LinkedHashMap<String, String>() // normalised -> kept, so the same link is only listed once
        for (candidate in raw) {
            val unwrapped = unwrapRedirect(candidate.trim())
            val safe = UrlSafety.parse(unwrapped)?.url ?: continue
            if (isLocalOrLiteral(safe)) continue
            if (safe.toHttpUrlOrNull() == null) continue
            if (safe.equals(pageUrl, ignoreCase = true)) continue
            out.putIfAbsent(UrlUtils.normalizeUrl(safe) ?: safe, safe)
            if (out.size >= MAX) break
        }
        return out.values.toList()
    }

    private fun isLocalOrLiteral(url: String): Boolean {
        val host = UrlUtils.hostOf(url)?.trimEnd('.') ?: return true
        return AddressPolicy.isLocalName(host) || AddressPolicy.literal(host) != AddressPolicy.Literal.NotLiteral
    }

    /** YouTube and Instagram send outgoing links through their own redirect pages; the real address is a parameter. */
    private fun unwrapRedirect(url: String): String {
        val http = url.toHttpUrlOrNull() ?: return url
        val host = http.host.lowercase(Locale.ROOT)
        val param = when {
            UrlUtils.hostMatches(host, "youtube.com") && http.encodedPath == "/redirect" -> "q"
            host == "l.instagram.com" || host == "l.threads.net" -> "u"
            UrlUtils.hostMatches(host, "google.com") && http.encodedPath == "/url" ->
                return http.queryParameter("q") ?: http.queryParameter("url") ?: url
            else -> return url
        }
        return http.queryParameter(param) ?: url
    }

    private fun youtube(text: String): List<String> {
        val out = ArrayList<String>()
        for (marker in YT_MARKER.findAll(text).take(20)) {
            val window = text.substring(marker.range.first, minOf(text.length, marker.range.first + YT_WINDOW))
            JSON_URL.findAll(window).forEach { m ->
                val value = unescape(m.groupValues[1])
                // "content" holds a display text such as "example.com"; only a dotted word without spaces is a link
                if (value.startsWith("http", ignoreCase = true) || (' ' !in value && '.' in value && '/' !in value.take(1))) {
                    out += if (value.startsWith("http", ignoreCase = true)) value else "https://$value"
                }
            }
        }
        return out
    }

    private fun sameAs(doc: org.jsoup.nodes.Document): List<String> {
        val out = ArrayList<String>()
        for (script in doc.select("script[type=application/ld+json]").take(10)) {
            val data = script.data().take(MAX_LD_JSON)
            if (PageReader.nestsTooDeep(data)) continue
            val root = try { JSONTokener(data).nextValue() } catch (e: JSONException) { continue }
            collect(root, 0, out)
        }
        return out
    }

    private fun collect(node: Any?, depth: Int, out: MutableList<String>) {
        if (depth > MAX_JSON_DEPTH || out.size > MAX * 4) return
        when (node) {
            is JSONObject -> {
                when (val same = node.opt("sameAs")) {
                    is String -> out += same
                    is JSONArray -> for (i in 0 until minOf(same.length(), MAX * 2)) (same.opt(i) as? String)?.let { out += it }
                }
                for (key in node.keys()) if (key != "sameAs") collect(node.opt(key), depth + 1, out)
            }
            is JSONArray -> for (i in 0 until minOf(node.length(), 50)) collect(node.opt(i), depth + 1, out)
        }
    }

    private fun unescape(raw: String): String = try {
        JSONTokener("\"$raw\"").nextValue() as? String ?: raw
    } catch (e: JSONException) {
        raw.replace("\\u0026", "&").replace("\\u002F", "/").replace("\\/", "/")
    }
}
