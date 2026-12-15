package com.stashista.core.domain

import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.TextSafety
import java.util.Locale

/**
 * Title and description cleaning (PARITY C07, C08), ported from v1.2 `Classifier.shortTitle` and `shortDescription`.
 * Page text is untrusted: the output also passes [TextSafety] (hidden and direction characters removed).
 */
object TitleCleaner {

    private const val MAX_INPUT = 2_000

    private val WHITESPACE = Regex("""\s+""")
    private val NOTIFICATION_COUNT = Regex("""^\(\d+\+?\)\s*""")
    private val SOCIAL_CAPTION = Regex(
        """^(.{1,100}?)\s+(?:\(@[^)]*\)\s+)?on\s+(Instagram|X|Twitter|Threads|TikTok|Facebook)\s*:\s*(.*)$""",
        RegexOption.IGNORE_CASE,
    )
    private val INSTAGRAM_PROFILE = Regex(
        """^(.+?)\s*(?:\(@[^)]*\))?\s*[•·]\s*Instagram photos and videos$""",
        RegexOption.IGNORE_CASE,
    )
    private val INSTAGRAM_PHOTO_BY = Regex(
        """^Instagram (?:photo|video|post|reel) by\s+(.+?)(?:\s*[•·].*)?$""",
        RegexOption.IGNORE_CASE,
    )
    private val INSTAGRAM_DESCRIPTION = Regex(
        """^[\d.,]+[KkMm]?\s+likes?,\s*[\d.,]+[KkMm]?\s+comments?\s*-\s*.+?\s+on\s+[^:]{3,40}:\s*(.*)$""",
        RegexOption.IGNORE_CASE,
    )
    private val HASHTAG_OR_MENTION = Regex("""[#@][\p{L}\p{N}_.]+""")
    private val INLINE_URL = Regex("""https?://\S+""")
    private val EMOJI = Regex("""[\p{So}\p{Cs}\uFE0F\u200D\u20E3\x{1F3FB}-\x{1F3FF}]""")

    private val AMAZON_PREFIX = Regex("""^amazon(?:\.[a-z]{2,3}){1,2}\s*:\s*""", RegexOption.IGNORE_CASE)
    private val AMAZON_SUFFIX = Regex("""\s*:\s*amazon(?:\.[a-z]{2,3}){1,2}\b.*$""", RegexOption.IGNORE_CASE)
    private val BUY_ONLINE_SUFFIX = Regex(
        """\s*[:|\-–—]\s*buy\s+.*?\bonline\b.*$""",
        RegexOption.IGNORE_CASE,
    )
    private val BUY_PREFIX = Regex(
        """^buy\s+(.+?)\s+(?:online\b.*|(?:at|for)\s+(?:the\s+)?(?:best|low|lowest|great)\s+prices?.*|from\s+.+|on\s+.+)$""",
        RegexOption.IGNORE_CASE,
    )
    private val ONLINE_AT_PRICE = Regex(
        """\s+online\s+at\s+(?:the\s+)?(?:best|low|lowest|great)\s+prices?\b.*$""",
        RegexOption.IGNORE_CASE,
    )
    private val PRICE_IN_INDIA = Regex("""\s*[-|:]?\s*price\s+in\s+india\b.*$""", RegexOption.IGNORE_CASE)
    private val SHOP_NOW_SUFFIX = Regex("""\s*[-|:–]\s*(?:shop|buy)\s+(?:online|now)\b.*$""", RegexOption.IGNORE_CASE)
    private val PIPE_SEPARATORS = Regex("""\s+[|•·»]\s+|\s*\|\s*""")
    private val DASH_SEPARATORS = Regex("""\s+[-–—]\s+|\s+::\s+""")
    private val COLON_SEPARATOR = Regex("""\s*:\s+""")
    private val DOMAIN_LIKE = Regex("""^[a-z0-9-]+(?:\.[a-z0-9-]+)+$""")

    private const val TRAILING_PUNCTUATION = ".,;:!?-–—|·•/\\\"'“”‘’(*&+[{<…_~#"
    private const val LEADING_PUNCTUATION = ".,;:!?-–—|·•/\\\"'“”‘’)*&+]}>…_~"

    private val KNOWN_SITE_NAMES = setOf(
        "youtube", "instagram", "facebook", "twitter", "tiktok", "reddit", "pinterest",
        "linkedin", "wikipedia", "medium", "amazon", "amazonin", "amazoncom", "amazoncouk",
        "flipkart", "flipkartcom", "myntra", "ajio", "meesho", "nykaa", "ebay", "etsy",
        "walmart", "walmartcom", "target", "bestbuy", "aliexpress", "temu", "shein", "github",
        "stackoverflow", "quora", "imdb", "netflix", "spotify", "google", "googlesearch",
        "threads", "snapchat", "discord", "telegram", "whatsapp", "bbc", "bbcnews", "cnn",
        "youtubemusic", "wikipediathefreeencyclopedia", "ikea", "zara", "hm", "nike",
        "adidas", "decathlon", "uniqlo", "croma", "snapdeal", "tatacliq", "reliancedigital",
    )

    private val JUNK_TITLES = setOf(
        "instagram", "login • instagram", "log in • instagram", "facebook", "log into facebook",
        "log in or sign up to view", "youtube", "x", "twitter", "tiktok", "tiktok - make your day",
        "threads", "reddit", "pinterest", "linkedin", "amazon.com", "amazon.in", "untitled",
        "just a moment...", "access denied", "page not found", "404 not found", "403 forbidden",
    )

    // ---------------------------------------------------------------------------------------
    // Text cleanup
    // ---------------------------------------------------------------------------------------

    /** Clean title of at most 8 words without site suffixes / shop boilerplate. Falls back to
     *  [fallbackDomain] (e.g. "example.com") when nothing usable remains. */
    fun shortTitle(raw: String?, fallbackDomain: String): String {
        val fallback = fallbackDomain.trim().ifBlank { "Untitled link" }
        var t = collapse(raw)
        if (t.isEmpty()) return fallback
        t = t.replace(NOTIFICATION_COUNT, "").trim()
        if (t.lowercase(Locale.ROOT) in JUNK_TITLES) return fallback

        socialTitle(t)?.let { social ->
            val limited = limitWords(social, 8)
            if (limited.isNotEmpty()) return limited
        }

        t = stripShoppingPhrases(t)
        t = stripSiteParts(t, fallbackDomain)
        if (fallbackDomain.isNotBlank() && Classifier.isShoppingHost(fallbackDomain)) t = simplifyShopTitle(t)
        t = stripWrappingQuotes(t)
        val result = limitWords(t, 8)
        return result.ifEmpty { fallback }
    }

    /** At most 20 words, with "…" appended when cut. "" for blank input. */
    fun shortDescription(raw: String?): String {
        var d = collapse(raw)
        if (d.isEmpty()) return ""
        INSTAGRAM_DESCRIPTION.matchEntire(d)?.let { match ->
            val caption = cleanCaption(match.groupValues[1])
            if (caption.isNotEmpty()) d = caption
        }
        d = stripWrappingQuotes(d)
        val words = d.split(WHITESPACE).filter { it.isNotEmpty() }
        if (words.size > 20) {
            return words.take(20).joinToString(" ").trimEnd { it in TRAILING_PUNCTUATION } + "…"
        }
        if (d.length > 220) {
            // Scripts without spaces (CJK etc.).
            return d.take(200).trimEnd { it in TRAILING_PUNCTUATION || it.isWhitespace() } + "…"
        }
        return d
    }

    private fun collapse(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return TextSafety.clean(raw, MAX_INPUT)
            .replace('\u00A0', ' ')
            .replace("\u200B", "")
            .replace("\u200E", "")
            .replace("\u200F", "")
            .replace(WHITESPACE, " ")
            .trim()
    }

    private fun stripWrappingQuotes(s: String): String {
        var t = s.trim()
        val quotes = "\"'“”‘’«»"
        while (t.length >= 2 && t.first() in quotes && t.last() in quotes) {
            t = t.substring(1, t.length - 1).trim()
        }
        if (t.isNotEmpty() && t.first() in quotes && t.count { it in quotes } == 1) t = t.drop(1).trim()
        return t
    }

    /** Titles like `Name on Instagram: "caption"` → caption words, else "Name – Instagram". */
    private fun socialTitle(t: String): String? {
        SOCIAL_CAPTION.matchEntire(t)?.let { match ->
            val name = match.groupValues[1].replace(Regex("""\s*\(@[^)]*\)"""), "").trim()
            val app = match.groupValues[2].let { if (it.equals("twitter", true)) "X" else it }
            var caption = match.groupValues[3]
                .replace(Regex("""\s*/\s*(?:X|Twitter)$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s*[•·|]\s*(?:Instagram|Threads|TikTok)$""", RegexOption.IGNORE_CASE), "")
            caption = cleanCaption(caption)
            if (caption.count { it.isLetterOrDigit() } >= 3) return caption
            return if (name.isNotEmpty()) "$name – ${appDisplayName(app)}" else null
        }
        INSTAGRAM_PROFILE.matchEntire(t)?.let { match ->
            val name = match.groupValues[1].trim()
            if (name.isNotEmpty()) return "$name – Instagram"
        }
        INSTAGRAM_PHOTO_BY.matchEntire(t)?.let { match ->
            val name = match.groupValues[1].replace(Regex("""\s*\(@[^)]*\)"""), "").trim()
            if (name.isNotEmpty()) return "$name – Instagram"
        }
        return null
    }

    private fun appDisplayName(app: String): String =
        FolderNormalizer.SOCIAL_APPS.firstOrNull { it.equals(app, ignoreCase = true) } ?: app

    private fun cleanCaption(raw: String): String {
        var c = stripWrappingQuotes(raw.trim())
        c = c.replace(INLINE_URL, " ")
            .replace(HASHTAG_OR_MENTION, " ")
            .replace(EMOJI, " ")
            .replace(WHITESPACE, " ")
            .trim()
        c = c.trimEnd { it in TRAILING_PUNCTUATION || it.isWhitespace() }
        c = c.trimStart { it in LEADING_PUNCTUATION || it.isWhitespace() }
        return stripWrappingQuotes(c)
    }

    private fun stripShoppingPhrases(input: String): String {
        var t = input
        fun apply(transform: (String) -> String) {
            val next = transform(t).trim()
            if (next.count { it.isLetterOrDigit() } >= 2) t = next
        }
        apply { it.replace(AMAZON_PREFIX, "") }
        apply { it.replace(AMAZON_SUFFIX, "") }
        apply { it.replace(BUY_ONLINE_SUFFIX, "") }
        apply { s -> BUY_PREFIX.matchEntire(s)?.groupValues?.get(1) ?: s }
        apply { it.replace(ONLINE_AT_PRICE, "") }
        apply { it.replace(PRICE_IN_INDIA, "") }
        apply { it.replace(SHOP_NOW_SUFFIX, "") }
        return t
    }

    /** Store titles: "Buy Roadster Men Black Shirt - Shirts for Men 123" → "Roadster Men Black Shirt". */
    private fun simplifyShopTitle(input: String): String {
        var t = input
        if (t.startsWith("buy ", ignoreCase = true)) {
            val rest = t.substring(4).trim()
            if (rest.split(WHITESPACE).size >= 2) t = rest
        }
        val parts = t.split(DASH_SEPARATORS).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size > 1 && parts.first().split(WHITESPACE).size >= 3) t = parts.first()
        return t
    }

    /** Removes " | Site", " - Site", " – Site", "Site: …" style parts. */
    private fun stripSiteParts(input: String, domain: String): String {
        var t = input
        // Pipe-like separators: the first non site-like segment is the content.
        val pipeParts = t.split(PIPE_SEPARATORS).map { it.trim() }.filter { it.isNotEmpty() }
        if (pipeParts.size > 1) {
            t = pipeParts.firstOrNull { !isSiteName(it, domain) } ?: pipeParts.first()
        }
        // Dashes: drop leading / trailing segments that are site names.
        var dashParts = t.split(DASH_SEPARATORS).map { it.trim() }.filter { it.isNotEmpty() }
        if (dashParts.size > 1) {
            while (dashParts.size > 1 && isSiteName(dashParts.last(), domain)) dashParts = dashParts.dropLast(1)
            while (dashParts.size > 1 && isSiteName(dashParts.first(), domain)) dashParts = dashParts.drop(1)
            t = dashParts.joinToString(" - ")
        }
        // Colons: "Site: Title" or "Title: Site".
        val colonParts = t.split(COLON_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }
        if (colonParts.size > 1) {
            var parts = colonParts
            while (parts.size > 1 && isSiteName(parts.last(), domain)) parts = parts.dropLast(1)
            while (parts.size > 1 && isSiteName(parts.first(), domain)) parts = parts.drop(1)
            if (parts.size != colonParts.size) t = parts.joinToString(": ")
        }
        return t.trim()
    }

    private fun isSiteName(segment: String, domain: String): Boolean {
        val s = segment.lowercase(Locale.ROOT).trim()
        if (s.isEmpty()) return true
        if (DOMAIN_LIKE.matches(s)) return true
        val compact = s.filter { it.isLetterOrDigit() }
        if (compact.isEmpty()) return true
        if (compact in KNOWN_SITE_NAMES) return true
        val base = registrableBase(domain)
        if (base.length >= 3) {
            val words = s.split(' ').size
            if (compact == base) return true
            if (compact.startsWith(base) && words <= 3) return true
            if (base.startsWith(compact) && compact.length >= 4) return true
        }
        return false
    }

    /** "amazon" for "amazon.co.in", "youtube" for "music.youtube.com". */
    private fun registrableBase(domain: String): String {
        val labels = domain.lowercase(Locale.ROOT).trim().split('.').filter { it.isNotEmpty() }
        if (labels.isEmpty()) return ""
        if (labels.size == 1) return labels[0].filter { it.isLetterOrDigit() }
        val secondLevel = setOf("co", "com", "org", "net", "gov", "ac", "edu", "ne", "or")
        val base = if (labels.size >= 3 && labels[labels.size - 2] in secondLevel && labels.last().length == 2) {
            labels[labels.size - 3]
        } else {
            labels[labels.size - 2]
        }
        return base.filter { it.isLetterOrDigit() }
    }

    /** First [max] words, unbalanced trailing parenthesis / punctuation removed. */
    private fun limitWords(text: String, max: Int): String {
        val words = text.split(WHITESPACE).filter { it.isNotEmpty() }
        var r = words.take(max).joinToString(" ")
        if (words.size > max) {
            val open = r.lastIndexOf('(')
            if (open > 0 && r.indexOf(')', open) < 0) {
                val cut = r.substring(0, open).trim()
                if (cut.isNotEmpty()) r = cut
            }
        }
        if (r.length > 80) {
            r = r.take(80)
            val space = r.lastIndexOf(' ')
            if (space > 40) r = r.substring(0, space)
        }
        r = r.trimEnd { it in TRAILING_PUNCTUATION || it.isWhitespace() }
        r = r.trimStart { it in LEADING_PUNCTUATION || it.isWhitespace() }
        return r.trim()
    }
}
