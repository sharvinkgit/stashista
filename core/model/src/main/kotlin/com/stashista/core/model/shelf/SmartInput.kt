package com.stashista.core.model.shelf

import com.stashista.core.model.ItemDraft
import com.stashista.core.model.LinkKind
import com.stashista.core.model.SiteNames
import com.stashista.core.model.TextSafety
import com.stashista.core.model.UrlSafety
import com.stashista.core.model.UrlUtils
import okhttp3.HttpUrl

sealed interface Detected {
    data class Link(val url: String, val shelf: Shelf, val kind: LinkKind, val name: String) : Detected
    data class Item(val draft: ItemDraft) : Detected
    data class Unknown(val text: String) : Detected
}

/** Reads typed or pasted text, which is untrusted input. Order: email, links, phone, address, unknown. */
object SmartInput {
    private const val MAX_INPUT = 20_000
    private const val MAX_LINKS = 50
    private const val MAX_NAME = 70
    private const val MAX_DETAIL = 500

    private val SPACES = Regex("""[\s\u00A0\u202F]+""")
    private val EMAIL_SEPARATORS = Regex("""[\s,;:<>()"']+""")
    private val EMAIL = Regex("""[\p{L}\p{N}._%+-]+@[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)+""")
    private val PHONE = Regex("""(?<![\w+])(?:\+|\()?\d[\d ()-]{8,20}\d(?!\w)""")
    private val WORDS = Regex("""[^\p{L}\p{M}]+""")
    private val ADDRESS_WORDS = (
        "road rd street nagar chowk peth colony lane marg sector near opp " +
            "रोड नगर चौक पेठ मार्ग गली रस्ता"
        ).split(' ').toSet()

    /** A bare "name.tld" without a path is a link only with one of these; "Dr.Smith" is not. */
    private val BARE_TLDS = "com in org net io be it gl co app dev me shop store online info biz ai ly xyz".split(' ').toSet()
    private val VIDEO_APPS = setOf("YouTube", "Instagram", "Pinterest", "Facebook", "TikTok")
    private val SHOPS = setOf("Amazon", "Flipkart", "Myntra", "Nykaa", "Nykaafashion", "Meesho")
    private val GOOGLE_HOST = Regex("""(maps\.)?google\.(com?\.)?[a-z]{2,3}""")

    private val FILE_ENDING = Regex("""(?i)\.(html?|php|aspx?)$""")
    private val THREE_LETTERS = Regex("""[\p{L}\p{M}]{3}""")
    private val NAME_SEPARATORS = Regex("""[-_+\s]+""")
    private val GENERIC_SEGMENT = Regex("""(?i)watch|reels?|shorts|pin|dp|gp|products?|videos?|item|itm\w*|wiki|index|en|hi|share|posts?|p""")

    fun detect(text: String): List<Detected> {
        var input = text
        // A cut must not leave half a link behind.
        if (input.length > MAX_INPUT) input = input.take(MAX_INPUT).dropLastWhile { !it.isWhitespace() }
        val clean = TextSafety.clean(input, MAX_INPUT).replace(SPACES, " ")
        if (clean.isEmpty()) return emptyList()
        return email(clean)?.let(::listOf)
            ?: links(clean).ifEmpty { listOf(phone(clean) ?: address(clean) ?: Detected.Unknown(clean)) }
    }

    /** A readable name from inside the link ("/paneer-butter-masala/" gives "Paneer butter masala"), or "". */
    fun nameFrom(url: String): String {
        if (url.length > UrlSafety.MAX_LENGTH) return ""
        val parsed = UrlUtils.parseHttpUrl(url) ?: return ""
        val segments = parsed.pathSegments
        if (isMap(parsed)) {
            val place = parsed.queryParameter("q") ?: parsed.queryParameter("query")
                ?: segments.getOrNull(segments.indexOf("place") + 1).takeIf { "place" in segments }
            return place?.takeIf { THREE_LETTERS.containsMatchIn(it) }?.let(::nice).orEmpty()
        }
        // The paths of these apps hold IDs and account names, not titles.
        if (UrlUtils.socialAppFor(url) in setOf("YouTube", "Instagram", "TikTok")) return ""
        return segments.map { it.replace(FILE_ENDING, "") }
            .filter { s ->
                THREE_LETTERS.containsMatchIn(s) && !GENERIC_SEGMENT.matches(s) &&
                    (NAME_SEPARATORS.containsMatchIn(s) || s.none(Char::isDigit))
            }
            .maxByOrNull { it.split(NAME_SEPARATORS).size }
            ?.let(::nice).orEmpty()
    }

    private fun nice(raw: String): String =
        TextSafety.clean(raw.replace(NAME_SEPARATORS, " "), MAX_NAME).replaceFirstChar { it.titlecase() }

    /** The words around a number or address, without the joining punctuation. */
    private fun label(text: String): String = nice(text.trim(' ', ':', ',', '-', '<', '>', '(', ')'))

    private fun item(kind: LinkKind, title: String, detail: String) =
        Detected.Item(ItemDraft(kind, title, detail.take(MAX_DETAIL), emptyList()))

    private fun email(text: String): Detected? {
        if (text.contains("http:", ignoreCase = true) || text.contains("https:", ignoreCase = true)) return null
        val address = text.split(EMAIL_SEPARATORS).map { it.trimEnd('.') }
            .firstOrNull { '@' in it && it.length <= 254 && EMAIL.matches(it) } ?: return null
        val rest = text.replace(address, " ").replace("mailto:", " ", ignoreCase = true)
        // Not nice(): names like "Anne-Marie" keep their hyphen.
        val name = TextSafety.clean(rest.replace(SPACES, " ").trim(' ', ':', ',', '-', '<', '>', '(', ')', '.'), MAX_NAME)
        return item(LinkKind.EMAIL, name, address)
    }

    private fun links(text: String): List<Detected.Link> =
        text.split(' ').asSequence()
            .filter { '.' in it && it.length <= UrlSafety.MAX_LENGTH }
            .mapNotNull(::url)
            .distinct()
            .take(MAX_LINKS)
            .map(::link)
            .toList()

    private fun url(token: String): String? {
        val url = UrlSafety.withoutUserInfo(UrlUtils.extractUrl(token) ?: return null)?.url ?: return null
        if (token.contains("http://", ignoreCase = true) || token.contains("https://", ignoreCase = true)) return url
        val parsed = UrlUtils.parseHttpUrl(url) ?: return null
        val likely = parsed.encodedPath != "/" || parsed.host.substringAfterLast('.') in BARE_TLDS ||
            token.contains("www.", ignoreCase = true)
        return url.takeIf { likely }
    }

    private fun link(url: String): Detected.Link {
        val parsed = UrlUtils.parseHttpUrl(url)
        if (parsed != null && isMap(parsed)) return Detected.Link(url, Shelf.OTHERS, LinkKind.MAP, nameFrom(url))
        val domain = UrlUtils.domainOf(url)
        val shelf = when {
            UrlUtils.socialAppFor(url) in VIDEO_APPS -> Shelf.VIDEOS
            domain == "fkrt.it" || SiteNames.nameOf(domain) in SHOPS -> Shelf.SHOPPING
            else -> Shelf.OTHERS
        }
        var name = nameFrom(url)
        if (name.isEmpty() && shelf == Shelf.OTHERS) name = SiteNames.nameOf(domain)
        return Detected.Link(url, shelf, LinkKind.LINK, name)
    }

    private fun isMap(url: HttpUrl): Boolean {
        val host = url.host.removePrefix("www.")
        val mapsPath = url.pathSegments.first() == "maps"
        return host == "maps.app.goo.gl" || (host == "goo.gl" && mapsPath) ||
            (GOOGLE_HOST.matches(host) && (mapsPath || host.startsWith("maps.")))
    }

    private fun phone(text: String): Detected? {
        val match = PHONE.findAll(text).firstOrNull { m -> m.value.count(Char::isDigit) in 10..13 } ?: return null
        val rest = text.removeRange(match.range).replace("tel:", " ", ignoreCase = true).replace(SPACES, " ")
        return item(LinkKind.PHONE, label(rest), match.value)
    }

    private fun address(text: String): Detected? {
        if (text.length <= 7 || (',' !in text && text.lowercase().split(WORDS).none { it in ADDRESS_WORDS })) return null
        val first = text.substringBefore(',').trim()
        val rest = text.substringAfter(',', "").trim()
        return if (first.isEmpty() || rest.isEmpty()) item(LinkKind.MAP, label(text), text)
        else item(LinkKind.MAP, label(first), rest)
    }
}
