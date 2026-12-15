package com.stashista.core.domain

import com.stashista.core.model.UrlUtils
import java.util.Locale

/**
 * Short links and Instagram / Facebook `/share/...` links are replaced by the address they lead to, and keyed by that
 * (PARITY A21, ported from v1.2 `LinkProcessor.chooseStoredUrl`). Login walls and other short links are never stored.
 * The destination comes from a page we do not trust: callers still pass it through `UrlSafety`.
 */
object ShareLinks {
    /** Short-link hosts whose destination is stored instead. */
    val SHORTENER_HOSTS: Set<String> = setOf(
        "amzn.to", "amzn.eu", "amzn.in", "amzn.asia", "a.co", "fkrt.it", "fkrt.cc", "fkrt.co",
        "fkrt.to", "dl.flipkart.com", "myntr.it", "ajiio.in", "msho.in", "bit.ly", "bitly.com",
        "tinyurl.com", "t.co", "goo.gl", "ow.ly", "buff.ly", "rebrand.ly", "cutt.ly",
        "shorturl.at", "is.gd", "lnkd.in", "pin.it", "vm.tiktok.com", "vt.tiktok.com",
        "spoti.fi", "s.click.aliexpress.com", "a.aliexpress.com", "bitli.in", "tiny.cc",
        "rb.gy", "t.ly", "shorturl.gg", "linktr.ee",
    )

    private val LOGIN_WALLS = listOf("/login", "/signin", "/sign-in", "/accounts/login", "/challenge", "/ap/signin")

    fun needsResolving(url: String): Boolean {
        val host = UrlUtils.hostOf(url) ?: return false
        return host in SHORTENER_HOSTS || isShareRedirect(url)
    }

    /** The address to store for [original], given where the page ended up ([finalUrl], null when nothing was read). */
    fun storedUrl(original: String, finalUrl: String?): String {
        if (finalUrl == null || !needsResolving(original)) return original
        val resolved = UrlUtils.normalizeUrl(finalUrl) ?: return original
        if (resolved == original) return original
        val path = UrlUtils.parseHttpUrl(resolved)?.encodedPath?.lowercase(Locale.ROOT).orEmpty()
        if (LOGIN_WALLS.any { path.startsWith(it) || path.contains("$it/") }) return original
        val host = UrlUtils.hostOf(resolved) ?: return original
        return if (host in SHORTENER_HOSTS) original else resolved // never turn a shortener into another shortener
    }

    private fun isShareRedirect(url: String): Boolean {
        val http = UrlUtils.parseHttpUrl(url) ?: return false
        val host = http.host.lowercase(Locale.ROOT)
        val social = UrlUtils.hostMatches(host, "instagram.com") || UrlUtils.hostMatches(host, "facebook.com")
        return social && http.pathSegments.firstOrNull()?.lowercase(Locale.ROOT) == "share"
    }
}
