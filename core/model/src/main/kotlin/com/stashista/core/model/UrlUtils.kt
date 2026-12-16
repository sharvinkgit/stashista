package com.stashista.core.model

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

/**
 * URL helpers: extraction from shared text, normalization (redirect unwrapping, tracking
 * parameter removal) and host based detection of social networks / direct images.
 * Pure Kotlin (no Android dependencies).
 */
object UrlUtils {

    /** Characters that terminate a URL inside free text. */
    private const val URL_BODY = """[^\s<>"'`{}|\\^\[\]“”‘’«»]"""

    private val HTTP_URL_REGEX = Regex("""(?i)https?://$URL_BODY+""")

    private val BARE_DOMAIN_REGEX = Regex(
        """(?i)(?<![\w@./:-])((?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+([a-z]{2,24}))(:\d{2,5})?(/$URL_BODY*)?"""
    )

    private val OTHER_SCHEME_REGEX = Regex("""^[a-z][a-z0-9+.-]*:(?!\d)""")

    /** "TLDs" that are really file extensions; a bare "notes.txt" is not a domain. */
    private val FILE_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic", "avif", "txt", "pdf", "doc",
        "docx", "xls", "xlsx", "ppt", "pptx", "zip", "rar", "mp3", "mp4", "mov", "avi", "mkv",
        "exe", "apk", "html", "htm", "php", "js", "css", "json", "xml", "kt", "java", "csv",
        "log", "tmp", "bak", "dat", "ini", "cfg", "yml", "yaml",
    )

    private val IMAGE_EXTENSIONS = setOf(
        "jpg", "jpeg", "jpe", "jfif", "pjpeg", "png", "apng", "gif", "webp", "bmp", "svg",
        "avif", "heic", "heif", "tif", "tiff",
    )

    private val GOOGLE_IMAGE_HOST = Regex("""^lh\d\.googleusercontent\.com$""")

    private val HOST_PREFIXES = listOf("www.", "m.", "mobile.")

    /** Host suffix → canonical social app name. Matches the host itself or any subdomain. */
    private val SOCIAL_HOSTS: List<Pair<String, String>> = listOf(
        "instagram.com" to "Instagram",
        "instagr.am" to "Instagram",
        "ig.me" to "Instagram",
        "facebook.com" to "Facebook",
        "fb.com" to "Facebook",
        "fb.watch" to "Facebook",
        "fb.me" to "Facebook",
        "youtube.com" to "YouTube",
        "youtu.be" to "YouTube",
        "youtube-nocookie.com" to "YouTube",
        "x.com" to "X",
        "twitter.com" to "X",
        "t.co" to "X",
        "fxtwitter.com" to "X",
        "vxtwitter.com" to "X",
        "fixupx.com" to "X",
        "wa.me" to "WhatsApp",
        "whatsapp.com" to "WhatsApp",
        "t.me" to "Telegram",
        "telegram.me" to "Telegram",
        "telegram.dog" to "Telegram",
        "telegram.org" to "Telegram",
        "tiktok.com" to "TikTok",
        "pin.it" to "Pinterest",
        "linkedin.com" to "LinkedIn",
        "lnkd.in" to "LinkedIn",
        "reddit.com" to "Reddit",
        "redd.it" to "Reddit",
        "snapchat.com" to "Snapchat",
        "threads.net" to "Threads",
        "threads.com" to "Threads",
        "discord.gg" to "Discord",
        "discord.com" to "Discord",
        "discordapp.com" to "Discord",
    )

    private val GLOBAL_TRACKING_PARAMS = setOf(
        "fbclid", "gclid", "gclsrc", "dclid", "gbraid", "wbraid", "msclkid", "yclid", "twclid",
        "ttclid", "igsh", "igshid", "mc_cid", "mc_eid", "ref_src", "ref_url", "_hsenc", "_hsmi",
        "mkt_tok", "oly_enc_id", "oly_anon_id", "vero_id", "rb_clickid", "__twitter_impression",
        "_branch_match_id", "_branch_referrer", "srsltid",
    )

    private val AMAZON_TRACKING_PARAMS = setOf(
        "ref", "ref_", "qid", "sr", "crid", "sprefix", "dib", "dib_tag", "content-id", "linkcode",
        "linkid", "social_share", "starsleft", "pd_rd_w", "pd_rd_wg", "pd_rd_r", "pd_rd_i",
        "pf_rd_p", "pf_rd_r", "pf_rd_s", "pf_rd_t", "pf_rd_i", "pf_rd_m", "sp_csd", "spla",
    )

    // ---------------------------------------------------------------------------------------
    // Extraction & normalization
    // ---------------------------------------------------------------------------------------

    /**
     * Finds the first http(s) URL in [text] (e.g. "Check this out https://… via @app"), or a
     * bare domain ("example.com/x" → "https://example.com/x"). The result is normalized.
     */
    fun extractUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val input = text.trim()
        for (match in HTTP_URL_REGEX.findAll(input)) {
            val candidate = cleanCandidate(match.value)
            normalizeUrl(candidate)?.let { return it }
        }
        for (match in BARE_DOMAIN_REGEX.findAll(input)) {
            val tld = match.groupValues[2].lowercase(Locale.ROOT)
            if (tld in FILE_EXTENSIONS) continue
            val candidate = cleanCandidate(match.value)
            normalizeUrl(candidate)?.let { return it }
        }
        return null
    }

    /**
     * Trims, adds https:// if missing, validates, unwraps known redirect wrappers and drops
     * common tracking parameters. Returns null when the input is not a usable web URL.
     */
    fun normalizeUrl(raw: String): String? = normalizeInternal(raw, 0)

    private fun normalizeInternal(raw: String, depth: Int): String? {
        var s = raw.trim().trim('<', '>', '"', '\'', '“', '”', '‘', '’', '«', '»').trim()
        if (s.isEmpty()) return null
        if (s.any { it.isWhitespace() }) {
            // Free text ("look at https://…"): pick the URL out of it.
            return if (depth == 0) extractUrl(s) else null
        }
        s = cleanCandidate(s)
        if (s.isEmpty()) return null
        val lower = s.lowercase(Locale.ROOT)
        s = when {
            lower.startsWith("http://") || lower.startsWith("https://") -> s
            lower.startsWith("//") -> "https:$s"
            OTHER_SCHEME_REGEX.containsMatchIn(lower) -> return null
            else -> "https://$s"
        }
        val url = s.toHttpUrlOrNull() ?: return null
        if (!isPlausibleHost(url.host)) return null
        if (depth < 3) {
            val inner = unwrapRedirect(url)
            if (inner != null) {
                normalizeInternal(inner, depth + 1)?.let { return it }
            }
        }
        return stripTracking(url).toString()
    }

    /** Strips trailing punctuation that is almost never part of a URL in prose. */
    private fun cleanCandidate(raw: String): String {
        var s = raw.trim()
        while (s.isNotEmpty()) {
            val last = s.last()
            val strip = when (last) {
                '.', ',', ';', ':', '!', '?', '…', '。', '，', '、', '！', '？', '"', '\'', '*',
                '>', '<', '“', '”', '‘', '’', '«', '»' -> true
                ')' -> s.count { it == '(' } < s.count { it == ')' }
                ']' -> s.count { it == '[' } < s.count { it == ']' }
                '}' -> s.count { it == '{' } < s.count { it == '}' }
                else -> false
            }
            if (!strip) break
            s = s.dropLast(1)
        }
        return s
    }

    private fun isPlausibleHost(host: String): Boolean {
        if (host.isEmpty()) return false
        if (host == "localhost") return true
        if (host.contains(':')) return true // IPv6 literal
        if (!host.contains('.')) return false
        val labels = host.split('.')
        return labels.none { it.isEmpty() }
    }

    /** Returns the wrapped destination of common redirect wrappers, or null. */
    private fun unwrapRedirect(url: HttpUrl): String? {
        val host = url.host.lowercase(Locale.ROOT)
        val path = url.encodedPath.lowercase(Locale.ROOT)
        val target = when {
            host.split('.').contains("google") && path == "/url" ->
                url.queryParameter("q") ?: url.queryParameter("url")
            (host == "l.facebook.com" || host == "lm.facebook.com" || host == "l.messenger.com") &&
                path.startsWith("/l.php") -> url.queryParameter("u")
            host == "l.instagram.com" -> url.queryParameter("u")
            host == "l.threads.net" || host == "l.threads.com" -> url.queryParameter("u")
            hostMatches(host, "youtube.com") && path == "/redirect" -> url.queryParameter("q")
            host == "out.reddit.com" -> url.queryParameter("url")
            hostMatches(host, "linkedin.com") && path.startsWith("/redir/") ->
                url.queryParameter("url")
            host == "href.li" -> url.encodedQuery
            else -> null
        } ?: return null
        val trimmed = target.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        return if (lower.startsWith("http://") || lower.startsWith("https://")) trimmed else null
    }

    /**
     * Only the tracker removal of [normalizeUrl]: no redirect unwrapping, no added scheme. Returns [url] unchanged when
     * it cannot be parsed or has no trackers.
     */
    fun stripTrackers(url: String): String {
        val parsed = url.toHttpUrlOrNull() ?: return url
        val stripped = stripTracking(parsed)
        return if (stripped == parsed) url else stripped.toString()
    }

    private fun stripTracking(url: HttpUrl): HttpUrl {
        var result = url
        val names = url.queryParameterNames
        if (names.isNotEmpty()) {
            val host = url.host.lowercase(Locale.ROOT)
            val builder = url.newBuilder()
            var changed = false
            for (name in names) {
                if (isTrackingParam(name, host)) {
                    builder.removeAllQueryParameters(name)
                    changed = true
                }
            }
            if (changed) result = builder.build()
        }
        // Amazon appends "/ref=…" tracking segments to product paths.
        if (result.host.split('.').contains("amazon")) {
            val segments = result.pathSegments
            val last = segments.lastOrNull()
            if (segments.size > 1 && last != null && last.startsWith("ref=")) {
                result = result.newBuilder().removePathSegment(segments.size - 1).build()
            }
        }
        // Chrome "scroll to text" fragments are never meaningful for a saved link.
        if (result.fragment?.startsWith(":~:") == true) {
            result = result.newBuilder().fragment(null).build()
        }
        return result
    }

    private fun isTrackingParam(name: String, host: String): Boolean {
        val n = name.lowercase(Locale.ROOT)
        if (n.startsWith("utm_")) return true
        if (n in GLOBAL_TRACKING_PARAMS) return true
        val isYouTube = hostMatches(host, "youtube.com") || hostMatches(host, "youtu.be")
        if (isYouTube && (n == "si" || n == "feature" || n == "pp")) return true
        if (hostMatches(host, "spotify.com") && n == "si") return true
        val isX = hostMatches(host, "x.com") || hostMatches(host, "twitter.com")
        if (isX && (n == "s" || n == "t")) return true
        if (host.split('.').contains("amazon")) {
            if (n in AMAZON_TRACKING_PARAMS) return true
            if (n.startsWith("pf_rd_") || n.startsWith("pd_rd_")) return true
        }
        return false
    }

    // ---------------------------------------------------------------------------------------
    // Host helpers
    // ---------------------------------------------------------------------------------------

    /** Parses [url] leniently (adds https:// when the scheme is missing). */
    fun parseHttpUrl(url: String): HttpUrl? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        trimmed.toHttpUrlOrNull()?.let { return it }
        if (trimmed.contains("://")) return null
        return "https://$trimmed".toHttpUrlOrNull()
    }

    /** Full lowercase host of [url] (subdomains kept), or null when unparsable. */
    fun hostOf(url: String): String? = parseHttpUrl(url)?.host?.lowercase(Locale.ROOT)

    /** True when [host] is [domain] or a subdomain of it. */
    fun hostMatches(host: String, domain: String): Boolean =
        host == domain || host.endsWith(".$domain")

    /** Host without "www." / "m." / "mobile.", lowercase. "" when unparsable. */
    fun domainOf(url: String): String {
        val host = hostOf(url) ?: return ""
        var h = host.trimEnd('.')
        var changed = true
        while (changed) {
            changed = false
            for (prefix in HOST_PREFIXES) {
                if (h.startsWith(prefix) && h.length > prefix.length &&
                    h.substring(prefix.length).contains('.')
                ) {
                    h = h.substring(prefix.length)
                    changed = true
                }
            }
        }
        return h
    }

    /** Canonical social app name (one of FolderNormalizer.SOCIAL_APPS) or null. */
    fun socialAppFor(url: String): String? {
        val host = hostOf(url) ?: return null
        val name = SOCIAL_HOSTS.firstOrNull { hostMatches(host, it.first) }?.second
            ?: if (host.split('.').contains("pinterest")) "Pinterest" else null
        name ?: return null
        return FolderNormalizer.SOCIAL_APPS.firstOrNull { it.equals(name, ignoreCase = true) } ?: name
    }

    private fun lowerSegments(url: String): List<String> =
        parseHttpUrl(url)?.pathSegments
            ?.filter { it.isNotEmpty() }
            ?.map { it.lowercase(Locale.ROOT) }
            ?: emptyList()

    fun isInstagram(url: String): Boolean = socialAppFor(url) == "Instagram"

    /** Instagram reel links: /reel/<id>, /reels/<id>, /<user>/reel/<id>. */
    fun isInstagramReel(url: String): Boolean {
        if (!isInstagram(url)) return false
        return lowerSegments(url).any { it == "reel" || it == "reels" }
    }

    /** Instagram posts, stories and IGTV: /p/, /stories/, /tv/. */
    fun isInstagramPostOrStory(url: String): Boolean {
        if (!isInstagram(url)) return false
        return lowerSegments(url).any { it == "p" || it == "stories" || it == "tv" }
    }

    fun isYouTube(url: String): Boolean = socialAppFor(url) == "YouTube"

    /** True when the URL itself points at an image file (by extension or image CDN pattern). */
    fun isImageUrl(url: String): Boolean {
        val http = parseHttpUrl(url) ?: return false
        val host = http.host.lowercase(Locale.ROOT)
        val lastSegment = http.pathSegments.lastOrNull { it.isNotEmpty() }?.lowercase(Locale.ROOT) ?: ""
        val ext = lastSegment.substringAfterLast('.', "")
        if (ext in IMAGE_EXTENSIONS) return true
        val isVideoExt = ext in setOf("mp4", "gifv", "webm", "m3u8", "mov")
        if (isVideoExt) return false
        val path = http.encodedPath.lowercase(Locale.ROOT)
        when {
            host == "i.imgur.com" && lastSegment.isNotEmpty() -> return true
            host == "pbs.twimg.com" && path.startsWith("/media/") -> return true
            host == "i.redd.it" || host == "preview.redd.it" -> return lastSegment.isNotEmpty()
            host == "i.pinimg.com" -> return true
            host == "images.unsplash.com" -> return true
            host == "i.ytimg.com" || host == "img.youtube.com" -> return true
            GOOGLE_IMAGE_HOST.matches(host) -> return true
            hostMatches(host, "cdninstagram.com") && lastSegment.isNotEmpty() -> return true
            hostMatches(host, "fbcdn.net") && lastSegment.isNotEmpty() -> return true
            host == "m.media-amazon.com" && path.startsWith("/images/") -> return true
            hostMatches(host, "ssl-images-amazon.com") && path.startsWith("/images/") -> return true
            hostMatches(host, "flixcart.com") && path.startsWith("/image/") -> return true
        }
        val format = (http.queryParameter("format") ?: http.queryParameter("fm"))
            ?.lowercase(Locale.ROOT)
        if (format != null && format in IMAGE_EXTENSIONS &&
            (host.contains("img") || host.contains("image") || host.contains("cdn") ||
                host.contains("twimg"))
        ) {
            return true
        }
        return false
    }
}
