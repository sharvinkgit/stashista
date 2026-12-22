package com.stashista.core.domain

import com.stashista.core.model.UrlUtils
import java.util.Locale

/**
 * Decides whether a creator's website is adult, so it can be hidden (PHASE4_DESIGN 8, SECURITY_PLAN 9.5). Only used on
 * links found on a creator's public profile, never on links the user saves. When in doubt the caller hides the site.
 *
 * - [list]: registrable domains. A host matches when it is one of them or a sub-domain of one.
 * - [keywords]: whole words only, found in the host's labels (split on `.` and `-`), the path and the page title.
 *   "sex" does not match "sussex" or "sexy-socks".
 */
class AdultSiteFilter private constructor(list: () -> Set<String>, keywords: () -> Set<String>) {
    constructor(list: Set<String>, keywords: Set<String>) : this({ list }, { keywords })

    // Read on first use: the app builds this on the main thread at start, and the lists are files in the app.
    private val domains by lazy { list().map { it.trim().lowercase(Locale.ROOT).removePrefix("www.") }.filter { it.isNotEmpty() }.toSet() }
    private val words by lazy { keywords().map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet() }

    /** True when [url] (or the page [title], when known) is adult. An address that cannot be read is not judged here. */
    fun isAdult(url: String, title: String?): Boolean {
        val http = UrlUtils.parseHttpUrl(url) ?: return false
        val host = http.host.lowercase(Locale.ROOT).trimEnd('.')
        if (inList(host)) return true
        if (host.split('.', '-').any { it in words }) return true
        if (http.pathSegments.any { seg -> WORD_BREAK.split(seg.lowercase(Locale.ROOT)).any { it in words } }) return true
        return title != null && WORD_BREAK.split(title.lowercase(Locale.ROOT)).any { it in words }
    }

    /** True when any of the [urls] (every hop of a redirect chain) is adult by address alone. */
    fun anyAdult(urls: Collection<String>): Boolean = urls.any { isAdult(it, null) }

    /** True when the page labels itself adult (the RTA label or a "rating: adult" meta tag). */
    fun hasAdultLabel(html: String): Boolean = LABEL.containsMatchIn(html.take(MAX_LABEL_SCAN))

    private fun inList(host: String): Boolean {
        var h = host
        while (true) {
            if (h in domains) return true
            val dot = h.indexOf('.')
            if (dot < 0) return false
            h = h.substring(dot + 1)
        }
    }

    companion object {
        private val WORD_BREAK = Regex("[^a-z0-9]+")
        private val LABEL = Regex("""RTA-5042-1996-1400-1577-RTA|<meta[^>]+name=["']rating["'][^>]+content=["']adult["']""", RegexOption.IGNORE_CASE)
        private const val MAX_LABEL_SCAN = 200_000

        private val bundled = AdultSiteFilter({ resource("adult_domains.txt") }, { resource("adult_words.txt") })

        /** The hand-made list shipped in the app (`adult_domains.txt`, `adult_words.txt`). Read once, at first use. */
        fun bundled(): AdultSiteFilter = bundled

        internal fun resource(name: String): Set<String> {
            val stream = checkNotNull(AdultSiteFilter::class.java.classLoader?.getResourceAsStream(name)) { "missing resource $name" }
            return stream.use { it.readBytes().toString(Charsets.UTF_8) }
                .lineSequence().map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
        }
    }
}
