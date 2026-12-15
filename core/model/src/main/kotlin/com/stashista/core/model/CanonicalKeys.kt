package com.stashista.core.model

import okhttp3.HttpUrl
import java.util.Locale

/**
 * The canonical duplicate key of a URL (v1.2 `DuplicateGuard.keyOf`; its memory sets are not ported, see PLAN FIX-10 and FIX-11).
 *
 * Every URL is reduced to the platform media id when there is one (`instagram:media:<shortcode>`, `youtube:video:<id>`,
 * `amazon.in:asin:<ASIN>` ...), otherwise to the normalized URL (host without www./m./mobile./mbasic./web., tracking
 * parameters removed, remaining parameters sorted, trailing slash and fragment dropped). Two different products or reels of one
 * site get different keys. "" means: not a usable web address. Pure function, safe on any thread.
 */
object CanonicalKeys {

    private val HOST_PREFIXES = listOf("www.", "m.", "mobile.", "mbasic.", "web.")

    /**
     * Query parameters that never identify content (on top of UrlUtils' tracking list).
     * Deliberately conservative: dropping a real content parameter would turn two different
     * pages into "duplicates", which is worse than missing a duplicate.
     */
    private val IGNORED_PARAMS = setOf(
        "ref", "ref_", "ref_src", "share", "shared", "share_id", "sharer", "feature", "si",
        "igsh", "igshid", "img_index", "spm", "scm", "otracker", "otracker1", "fm", "iid",
        "ssid", "lid", "srno", "ppt", "ppn", "affid", "affextparam1", "affextparam2", "cmpid",
        "_pos", "_sid", "_ss", "_psq", "clickid", "click_id", "trk", "trackingid", "referrer",
        "is_from_webapp", "sender_device", "web_id", "mibextid", "rdid", "fbclid", "gclid",
    )

    private val INSTAGRAM_RESERVED = setOf(
        "p", "reel", "reels", "tv", "stories", "explore", "accounts", "direct", "about",
        "developer", "legal", "web", "emails", "challenge", "s", "ar", "topics", "lite",
    )
    private val YOUTUBE_ID = Regex("""^[A-Za-z0-9_-]{11}$""")
    private val ASIN = Regex("""^[A-Za-z0-9]{10}$""")
    private val DIGITS = Regex("""^\d{3,}$""")

    /**
     * Canonical duplicate key of [url]; "" when the input is not a usable web URL.
     * Pure function (no I/O), safe on any thread.
     */
    fun keyOf(url: String): String {
        val normalized = UrlUtils.normalizeUrl(url) ?: return ""
        val http = UrlUtils.parseHttpUrl(normalized) ?: return ""
        val host = bareHost(http.host)
        val segs = http.pathSegments.filter { it.isNotEmpty() }
        mediaKey(host, segs, http)?.let { return it }
        return genericKey(host, segs, http)
    }

    private fun bareHost(raw: String): String {
        var h = raw.lowercase(Locale.ROOT).trimEnd('.')
        var changed = true
        while (changed) {
            changed = false
            for (prefix in HOST_PREFIXES) {
                if (h.startsWith(prefix) && h.substring(prefix.length).contains('.')) {
                    h = h.substring(prefix.length)
                    changed = true
                }
            }
        }
        return h
    }

    private fun matches(host: String, domain: String) = UrlUtils.hostMatches(host, domain)

    private fun lower(segs: List<String>) = segs.map { it.lowercase(Locale.ROOT) }

    /** Platform ids (case of ids is kept: Instagram shortcodes are case-sensitive). */
    private fun mediaKey(host: String, segs: List<String>, http: HttpUrl): String? {
        val low = lower(segs)
        when {
            matches(host, "instagram.com") || host == "instagr.am" -> {
                // /share/reel/<token>, /share/p/<token>: the token is a share id, not the media
                // shortcode. Keyed by URL; LinkProcessor stores the resolved /reel/<code> URL.
                if (low.firstOrNull() == "share") return null
                for (marker in listOf("p", "reel", "reels", "tv")) {
                    val i = low.indexOf(marker)
                    if (i >= 0 && i <= 1) segs.getOrNull(i + 1)?.let { return "instagram:media:$it" }
                }
                if (low.firstOrNull() == "stories" && segs.size >= 3) return "instagram:story:${segs[2]}"
                if (segs.size == 1 && low[0] !in INSTAGRAM_RESERVED) return "instagram:user:${low[0]}"
                return null
            }
            matches(host, "youtube.com") || host == "youtu.be" || matches(host, "youtube-nocookie.com") -> {
                val id = when {
                    host == "youtu.be" -> segs.firstOrNull()
                    low.firstOrNull() in setOf("shorts", "live", "embed", "v", "e") -> segs.getOrNull(1)
                    else -> http.queryParameter("v")
                }
                if (id != null && YOUTUBE_ID.matches(id)) return "youtube:video:$id"
                val first = segs.firstOrNull()
                if (first != null && first.startsWith("@") && segs.size <= 2) {
                    return "youtube:channel:${first.lowercase(Locale.ROOT)}"
                }
                if (low.firstOrNull() == "channel" && segs.size >= 2) return "youtube:channel:${segs[1]}"
                if (low.firstOrNull() == "playlist") http.queryParameter("list")?.let { return "youtube:playlist:$it" }
                return null
            }
            matches(host, "tiktok.com") -> {
                for (marker in listOf("video", "photo", "v")) {
                    val i = low.indexOf(marker)
                    if (i >= 0) segs.getOrNull(i + 1)?.takeIf { DIGITS.matches(it) }?.let { return "tiktok:video:$it" }
                }
                val first = segs.firstOrNull()
                if (first != null && first.startsWith("@") && segs.size == 1) {
                    return "tiktok:user:${first.lowercase(Locale.ROOT)}"
                }
                return null
            }
            matches(host, "x.com") || matches(host, "twitter.com") || host in setOf("fxtwitter.com", "vxtwitter.com", "fixupx.com") -> {
                val i = low.indexOf("status")
                if (i >= 0) segs.getOrNull(i + 1)?.takeIf { DIGITS.matches(it) }?.let { return "x:status:$it" }
                if (segs.size == 1 && low[0] !in setOf("home", "explore", "search", "i", "settings", "notifications", "messages")) {
                    return "x:user:${low[0]}"
                }
                return null
            }
            matches(host, "facebook.com") || host == "fb.com" -> {
                val reel = low.indexOf("reel")
                if (reel >= 0) segs.getOrNull(reel + 1)?.takeIf { DIGITS.matches(it) }?.let { return "facebook:video:$it" }
                val videos = low.indexOf("videos")
                if (videos >= 0) segs.getOrNull(videos + 1)?.takeIf { DIGITS.matches(it) }?.let { return "facebook:video:$it" }
                if (low.firstOrNull() == "watch") http.queryParameter("v")?.takeIf { DIGITS.matches(it) }?.let { return "facebook:video:$it" }
                return null
            }
            host.split('.').contains("pinterest") || host == "pin.it" -> {
                val i = low.indexOf("pin")
                if (i >= 0) segs.getOrNull(i + 1)?.takeIf { DIGITS.matches(it) }?.let { return "pinterest:pin:$it" }
                return null
            }
            matches(host, "threads.net") || matches(host, "threads.com") -> {
                val i = low.indexOf("post")
                if (i >= 0) segs.getOrNull(i + 1)?.let { return "threads:post:$it" }
                return null
            }
            matches(host, "reddit.com") -> {
                val i = low.indexOf("comments")
                if (i >= 0) segs.getOrNull(i + 1)?.let { return "reddit:post:${it.lowercase(Locale.ROOT)}" }
                return null
            }
            host == "redd.it" -> return segs.firstOrNull()?.let { "reddit:post:${it.lowercase(Locale.ROOT)}" }
            host.split('.').contains("amazon") -> {
                for (marker in listOf("dp", "product", "d", "asin")) {
                    val i = low.indexOf(marker)
                    if (i >= 0) segs.getOrNull(i + 1)?.takeIf { ASIN.matches(it) }?.let {
                        return "$host:asin:${it.uppercase(Locale.ROOT)}"
                    }
                }
                return null
            }
            matches(host, "flipkart.com") -> {
                val pid = http.queryParameter("pid")?.takeIf { it.isNotBlank() }
                val itm = segs.firstOrNull { it.startsWith("itm", ignoreCase = true) }
                if (low.contains("p") && (pid != null || itm != null)) {
                    return "flipkart.com:item:" + (pid ?: itm!!).uppercase(Locale.ROOT)
                }
                return null
            }
            matches(host, "myntra.com") -> {
                // …/<brand>/<slug>/<numeric id>/buy
                if (low.lastOrNull() == "buy") segs.getOrNull(segs.size - 2)?.takeIf { DIGITS.matches(it) }
                    ?.let { return "myntra.com:item:$it" }
                return null
            }
            else -> return null
        }
    }

    private fun genericKey(host: String, segs: List<String>, http: HttpUrl): String {
        val params = ArrayList<Pair<String, String>>()
        for (name in http.queryParameterNames) {
            val n = name.lowercase(Locale.ROOT)
            if (n.startsWith("utm_")) continue
            if (n in IGNORED_PARAMS) continue
            for (value in http.queryParameterValues(name)) params.add(name to (value ?: ""))
        }
        params.sortWith(compareBy({ it.first }, { it.second }))
        val sb = StringBuilder(host)
        // change: v1.2 dropped the port, so localhost:8080/x and localhost:9090/x were one link.
        if (http.port != HttpUrl.defaultPort(http.scheme)) sb.append(':').append(http.port)
        val path = segs.joinToString("/")
        if (path.isNotEmpty()) sb.append('/').append(path)
        if (params.isNotEmpty()) {
            sb.append('?')
            params.forEachIndexed { i, (k, v) ->
                if (i > 0) sb.append('&')
                sb.append(k)
                if (v.isNotEmpty()) sb.append('=').append(v)
            }
        }
        return sb.toString()
    }
}
