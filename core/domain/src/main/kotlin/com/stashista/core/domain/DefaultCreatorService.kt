package com.stashista.core.domain

import com.stashista.core.domain.net.FetchKind
import com.stashista.core.domain.net.FetchProblem
import com.stashista.core.domain.net.FetchResult
import com.stashista.core.domain.net.GuardedHttp
import com.stashista.core.model.CreatorRepository
import com.stashista.core.model.CreatorService
import com.stashista.core.model.CreatorSite
import com.stashista.core.model.Failure
import com.stashista.core.model.Outcome
import com.stashista.core.model.SiteKind
import com.stashista.core.model.UrlSafety
import com.stashista.core.model.UrlUtils
import kotlinx.coroutines.flow.first
import org.jsoup.Jsoup
import java.io.File

/**
 * The creator contract (PARITY I09). Everything read from the network is untrusted and goes through [GuardedHttp] and the
 * shared [HostThrottle]. [tempDir] gives the folder that receives the profile picture for `PhotoSanitizer`; the caller deletes the file.
 *
 * "Adult" is judged by [filter] on every hop of the redirect chain, the page title and the page's own label; a site that
 * cannot be read is refused as unclear (SECURITY_PLAN 9.5).
 */
class DefaultCreatorService(
    private val resolver: CreatorResolver,
    private val creators: CreatorRepository,
    private val http: GuardedHttp,
    private val throttle: HostThrottle,
    private val tempDir: () -> File, // a function: asking Android for the cache folder touches the disk
    private val filter: AdultSiteFilter = AdultSiteFilter.bundled(),
) : CreatorService {

    override fun refreshSoon(creatorIds: Collection<String>?) = resolver.refreshSoon(creatorIds)

    override suspend fun addSite(creatorId: String, url: String): Outcome<Unit> {
        if (creators.get(creatorId) == null) return Outcome.Failed(Failure.NOT_FOUND)
        val safe = UrlSafety.parse(url.trim()) ?: return Outcome.Failed(Failure.INVALID_LINK)
        val host = UrlUtils.hostOf(safe.url)?.lowercase().orEmpty()
        if (host.isEmpty() || UrlUtils.socialAppFor(safe.url) != null) return Outcome.Failed(Failure.INVALID_LINK)
        if (filter.isAdult(safe.url, null)) return Outcome.Failed(Failure.SITE_BLOCKED)
        val page = fetch(safe.url, FetchKind.PAGE)
        if (page is FetchResult.Failed) {
            val f = page.failure
            return Outcome.Failed(if (f == Failure.OFFLINE || f == Failure.TIMEOUT) f else Failure.SITE_BLOCKED)
        }
        page as FetchResult.Ok
        val html = String(page.body, Charsets.UTF_8)
        if (page.status !in 200..299 || filter.anyAdult(page.hops + page.finalUrl) || filter.hasAdultLabel(html) ||
            filter.isAdult(page.finalUrl, Jsoup.parse(html).title())
        ) {
            return Outcome.Failed(Failure.SITE_BLOCKED)
        }
        // putSites replaces the automatic sites, so those are passed back unchanged.
        val kept = creators.observeSites(setOf(creatorId)).first().filter { !it.addedByUser }
        val domain = host.removePrefix("www.")
        creators.putSites(creatorId, kept + CreatorSite(0, creatorId, safe.url, domain, SiteKind.SHOP, addedByUser = true))
        return Outcome.Ok(Unit)
    }

    override suspend fun fetchProfilePhoto(profileUrl: String): Outcome<String> {
        val safe = UrlSafety.parse(profileUrl.trim()) ?: return Outcome.Failed(Failure.INVALID_LINK)
        if (filter.isAdult(safe.url, null)) return Outcome.Failed(Failure.SITE_BLOCKED)
        if (UrlUtils.socialAppFor(safe.url) == "X") return Outcome.Failed(Failure.SITE_BLOCKED) // never fetched (PARITY I04)
        val page = fetch(safe.url, FetchKind.PAGE)
        if (page is FetchResult.Failed) return Outcome.Failed(page.failure)
        page as FetchResult.Ok
        val doc = Jsoup.parse(String(page.body, Charsets.UTF_8), page.finalUrl)
        val picture = doc.select("meta[property=og:image], meta[name=twitter:image]").firstNotNullOfOrNull { m ->
            UrlSafety.parse(m.absUrl("content"))?.url
        } ?: return Outcome.Failed(Failure.SITE_BLOCKED)
        val image = fetch(picture, FetchKind.IMAGE)
        if (image is FetchResult.Failed) return Outcome.Failed(image.failure)
        image as FetchResult.Ok
        if (image.status !in 200..299) return Outcome.Failed(Failure.SITE_BLOCKED)
        return try {
            val dir = tempDir().apply { mkdirs() }
            val file = File.createTempFile("profile", ".img", dir)
            file.writeBytes(image.body)
            Outcome.Ok(file.path)
        } catch (e: java.io.IOException) {
            Outcome.Failed(Failure.STORAGE)
        }
    }

    private suspend fun fetch(url: String, kind: FetchKind): FetchResult {
        val host = UrlUtils.hostOf(url).orEmpty()
        return throttle.run(host) { http.fetch(url, kind) } ?: FetchResult.Failed(FetchProblem.HTTP_STATUS, 429)
    }
}
