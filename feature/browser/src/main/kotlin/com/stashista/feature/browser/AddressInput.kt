package com.stashista.feature.browser

import com.stashista.core.model.UrlSafety
import com.stashista.core.model.UrlUtils
import java.net.URLEncoder
import java.util.Locale

/** The address bar (PARITY K02). */
internal object AddressInput {
    private const val SEARCH = "https://duckduckgo.com/?q="
    private const val MAX_QUERY = 2_000

    /**
     * Full web addresses and bare domains open; any other text searches DuckDuckGo. Whatever loads must pass
     * [UrlSafety], so typed `javascript:`, `file:` or `intent:` text becomes a search, never a page. Null for blank input.
     */
    fun resolve(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase(Locale.ROOT)
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            UrlSafety.parse(UrlUtils.normalizeUrl(text) ?: text)?.let { return it.url }
            UrlSafety.parse(text)?.let { return it.url }
        } else {
            val looksLikeAddress = text.none { it.isWhitespace() } && !text.endsWith('.') &&
                (text.contains('.') || lower.startsWith("localhost"))
            if (looksLikeAddress) UrlUtils.normalizeUrl(text)?.let { UrlSafety.parse(it) }?.let { return it.url }
        }
        return SEARCH + URLEncoder.encode(text.take(MAX_QUERY), "UTF-8")
    }

    /** The real host for the address bar: no user name part, and the `xn--` form for look-alike names. */
    fun displayHost(url: String): String = UrlSafety.withoutUserInfo(url)?.displayHost.orEmpty()
}
