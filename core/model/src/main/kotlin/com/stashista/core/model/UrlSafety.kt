package com.stashista.core.model

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.IDN
import java.util.Locale

/**
 * A web address that passed [UrlSafety]. [host] is the real host in ASCII (`xn--` for other alphabets).
 * [displayHost] is what the user sees: the host as written, or its `xn--` form when a part of it mixes alphabets
 * or uses only letters that look like Latin ones.
 */
data class SafeUrl(val url: String, val host: String, val displayHost: String)

/**
 * The one gate for web addresses from outside: shared links, files, pages, other apps (SECURITY_PLAN 2.1).
 * Only `http` and `https`, at most [MAX_LENGTH] characters, a real host, no user name or password,
 * no control, space, direction or other invisible characters, no backslashes.
 *
 * Limits: the look-alike check covers mixed alphabets and whole-word Cyrillic, Greek and Armenian look-alikes. It
 * does not know every confusable letter (for example Latin "ɑ" for "a"), so received links must also show the real
 * host next to any site name.
 */
object UrlSafety {

    const val MAX_LENGTH = 2_048

    private val ASCII_HOST = Regex("""^[a-z0-9.-]+$""")
    private val IPV4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    /** Letters that read as Latin ones when a host part is written only in them (in the style of Chrome's IDN rules). */
    private val LOOKALIKES = mapOf(
        Character.UnicodeScript.CYRILLIC to "асԁеһіјӏорԛѕԝхуъьҽпгѵѡ",
        Character.UnicodeScript.GREEK to "οαικνρτυχ",
        Character.UnicodeScript.ARMENIAN to "օսցհոզ",
    )

    /** Alphabets that are normally written together in one name. */
    private val CJK_MIXES = listOf(
        setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA),
        setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HANGUL),
        setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.BOPOMOFO),
    )

    /** For received data: anything with a user name or password part is refused. */
    fun parse(text: String): SafeUrl? = check(text, allowUserInfo = false)

    /**
     * For the user's own links, only after the user was warned: the same checks, but a user name or password
     * part is removed, so `https://google.com@evil.example/` becomes `https://evil.example/`.
     */
    fun withoutUserInfo(text: String): SafeUrl? = check(text, allowUserInfo = true)

    private fun check(text: String, allowUserInfo: Boolean): SafeUrl? {
        if (text.length > MAX_LENGTH) return null // before anything else reads the text
        val schemeEnd = when {
            text.startsWith("https://", ignoreCase = true) -> 8
            text.startsWith("http://", ignoreCase = true) -> 7
            else -> return null
        }
        if (text.codePoints().anyMatch { isForbidden(it) }) return null
        val authorityEnd = text.indexOfAny(charArrayOf('/', '?', '#'), schemeEnd).let { if (it < 0) text.length else it }
        val parsed = text.toHttpUrlOrNull() ?: return null
        // Both ways: the parser skips extra slashes (https:///name@host), the text check sees an empty name (https://@host).
        val hasUserInfo = text.substring(schemeEnd, authorityEnd).contains('@') || parsed.username.isNotEmpty() || parsed.password.isNotEmpty()
        if (hasUserInfo && !allowUserInfo) return null

        val url = if (hasUserInfo) parsed.newBuilder().username("").password("").build() else parsed
        val host = url.host.lowercase(Locale.ROOT)
        if (!isRealHost(host)) return null
        val result = url.toString()
        if (result.length > MAX_LENGTH) return null
        return SafeUrl(result, host, displayHost(host))
    }

    private fun isForbidden(cp: Int): Boolean = cp == '\\'.code || when (Character.getType(cp).toByte()) {
        Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED,
        Character.SPACE_SEPARATOR, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
        -> true
        else -> false
    }

    private fun isRealHost(host: String): Boolean {
        if (host == "localhost" || IPV4.matches(host) || host.contains(':')) return true // IPv6 comes without brackets
        if (!ASCII_HOST.matches(host) || !host.contains('.')) return false
        return host.split('.').none { it.isEmpty() || it.startsWith('-') || it.endsWith('-') }
    }

    private fun displayHost(host: String): String {
        if (!host.contains("xn--")) return host
        val labels = host.split('.').map { label ->
            if (!label.startsWith("xn--")) return@map label
            val unicode = try {
                IDN.toUnicode(label, IDN.ALLOW_UNASSIGNED)
            } catch (e: IllegalArgumentException) {
                return host
            }
            if (unicode == label || looksMisleading(unicode)) return host
            unicode
        }
        return labels.joinToString(".")
    }

    private fun looksMisleading(label: String): Boolean {
        val scripts = label.codePoints().toArray()
            .map { Character.UnicodeScript.of(it) }
            .filter { it != Character.UnicodeScript.COMMON && it != Character.UnicodeScript.INHERITED }
            .toSet()
        if (scripts.size > 1) return CJK_MIXES.none { it.containsAll(scripts) }
        val lookalikes = LOOKALIKES[scripts.singleOrNull()] ?: return false
        return label.all { it in lookalikes || !it.isLetter() }
    }
}
