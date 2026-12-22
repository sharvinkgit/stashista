package com.stashista.core.domain

import com.stashista.core.domain.net.FetchKind
import com.stashista.core.domain.net.FetchResult
import com.stashista.core.domain.net.GuardedHttp
import com.stashista.core.model.CreatorSite
import com.stashista.core.model.SiteKind
import com.stashista.core.model.UrlUtils
import org.jsoup.Jsoup
import java.io.ByteArrayInputStream

/** How many more pages may be read in this pass; shared by the link-in-bio reads and the site reads. */
class ReadBudget(private var left: Int) {
    @Synchronized fun take(): Boolean = if (left > 0) { left--; true } else false
}

/**
 * Turns the web links of a creator's bio into the creator's sites (PHASE4_DESIGN 8, SECURITY_PLAN 9.5). Every link that is
 * not a social profile or a link-in-bio page is read once through [GuardedHttp] and the shared [HostThrottle]. A site is
 * hidden when any hop of its redirect chain is adult, the page labels itself adult, or it cannot be read: unsure means hidden.
 * Kept: POPULAR (the host is in the bundled list, not read at all) and SHOP (the page shows a shop platform). Anything else
 * is dropped. Pages are untrusted; nothing from them is run.
 */
class CreatorSites(
    private val http: GuardedHttp,
    private val throttle: HostThrottle,
    private val filter: AdultSiteFilter,
    private val popular: Set<String>? = null, // tests; else [POPULAR_SITES], read at first use (not on the main thread at start)
) {
    /** The automatic sites of [creatorId], ids 0 (the store gives the real ones). At most one per domain. */
    suspend fun classify(creatorId: String, bioLinks: List<String>, budget: ReadBudget = ReadBudget(MAX_READS)): List<CreatorSite> {
        val out = LinkedHashMap<String, CreatorSite>()
        var reads = 0
        for (link in bioLinks) {
            if (UrlUtils.socialAppFor(link) != null || BioLinks.isLinkInBio(link)) continue
            val host = UrlUtils.hostOf(link) ?: continue
            if (filter.isAdult(link, null)) continue
            if (isPopular(host)) {
                UrlUtils.domainOf(link).takeIf { it.isNotEmpty() }?.let { out.putIfAbsent(it, CreatorSite(0, creatorId, link, it, SiteKind.POPULAR, false)) }
                continue
            }
            if (reads++ >= MAX_READS || !budget.take()) break
            val site = readShop(creatorId, link, host) ?: continue
            out.putIfAbsent(site.domain, site)
        }
        return out.values.toList()
    }

    /** Exactly a listed domain or "www." plus one. Any other sub-domain (x.tumblr.com) is somebody's own page: it is read. */
    private fun isPopular(host: String): Boolean = host.removePrefix("www.") in (popular ?: POPULAR_SITES)

    private suspend fun readShop(creatorId: String, link: String, host: String): CreatorSite? {
        val result = throttle.run(host) { http.fetch(link, FetchKind.PAGE) } ?: return null
        val ok = result as? FetchResult.Ok ?: return null // unreachable or refused: hidden
        if (ok.status == 429 || ok.status == 403) throttle.block(host, REST_MS)
        if (ok.status !in 200..299) return null
        if (filter.anyAdult(ok.hops + ok.finalUrl)) return null
        val html = String(ok.body, Charsets.UTF_8)
        if (filter.hasAdultLabel(html)) return null
        val doc = try { Jsoup.parse(ByteArrayInputStream(ok.body), null, ok.finalUrl) } catch (e: java.io.IOException) { return null }
        if (filter.isAdult(ok.finalUrl, doc.title())) return null
        if (!showsShop(doc, html)) return null
        val domain = UrlUtils.domainOf(ok.finalUrl).takeIf { it.isNotEmpty() } ?: return null
        return CreatorSite(0, creatorId, ok.finalUrl, domain, SiteKind.SHOP, false)
    }

    private fun showsShop(doc: org.jsoup.nodes.Document, html: String): Boolean {
        val scripts = doc.select("script").joinToString("\n") { it.data() }.take(PageReader.MAX_SCRIPT_CHARS)
        if (PageReader.isShopify(doc, scripts)) return true
        if (html.take(PageReader.MAX_SCRIPT_CHARS).contains("woocommerce", ignoreCase = true)) return true
        return doc.select("script[type=application/ld+json]").any { SHOP_TYPE.containsMatchIn(it.data().take(LD_CHARS)) }
    }

    companion object {
        private const val MAX_READS = 8
        private const val REST_MS = 30L * 60 * 1000
        private const val LD_CHARS = 200_000
        private val SHOP_TYPE = Regex(""""@type"\s*:\s*\[?\s*"(?:Product|ProductGroup|Offer|AggregateOffer)"""")

        /** Mainstream sites a creator may link (`popular_sites.txt`). */
        val POPULAR_SITES: Set<String> by lazy { AdultSiteFilter.resource("popular_sites.txt") }
    }
}
