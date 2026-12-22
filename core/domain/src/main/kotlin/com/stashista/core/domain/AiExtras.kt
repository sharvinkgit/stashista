package com.stashista.core.domain

import com.stashista.core.model.AiAnswer
import com.stashista.core.model.AiItem
import com.stashista.core.model.CreatorRepository
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.PriceText
import com.stashista.core.model.RangeSource
import com.stashista.core.model.SitePriceRange
import com.stashista.core.model.SitePriceRepository
import com.stashista.core.model.TextSafety
import com.stashista.core.model.UrlUtils
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * The shop price range and the creator that ride along with an AI sort (PHASE4_DESIGN 15, P4-13b). Never a request of
 * their own. The answer is untrusted: it only fills what neither the user nor the app's own reading has set.
 * Without a repository the matching question is not asked.
 */
internal class AiExtras(
    private val links: LinkRepository,
    private val sitePrices: SitePriceRepository?,
    private val creators: CreatorRepository?,
    private val now: () -> Long,
    private val zone: () -> ZoneId,
) {
    /** Shops whose check is counted but whose link has not reached a provider yet. */
    private val unsent = ConcurrentHashMap.newKeySet<String>()

    /** [item] with the two questions set for [link] as it is now. Call just before sending: it counts the shop's check. */
    suspend fun ask(item: AiItem, link: LinkItem, wantsShopRange: Boolean, wantsCreator: Boolean): AiItem = item.copy(
        wantsShopRange = wantsShopRange && link.category == LinkCategory.PRODUCT && mayAskShop(domainOf(link)),
        wantsCreator = wantsCreator && creators != null && needsCreator(link),
    )

    /** After the call: [notReached] are the links of [items] whose question is to be asked again. */
    fun sent(items: List<Pair<AiItem, LinkItem>>, notReached: Set<Long>) {
        for ((item, link) in items) {
            if (!item.wantsShopRange) continue
            if (item.linkId in notReached) unsent += domainOf(link) else unsent -= domainOf(link)
        }
    }

    suspend fun apply(linkId: Long, answer: AiAnswer, asked: AiItem) {
        val link = links.get(linkId) ?: return
        if (asked.wantsShopRange) putRange(link, answer)
        if (asked.wantsCreator) putCreator(link, answer)
    }

    private fun domainOf(link: LinkItem) = SitePrices.domainKey(link.domain.ifBlank { link.url })

    /** A range read from the shop is never replaced, so such a shop is not asked about either. */
    private suspend fun openForAi(repo: SitePriceRepository, domain: String) =
        repo.observeAll().first()[domain].let { it == null || it.source == RangeSource.AI }

    private suspend fun mayAskShop(domain: String): Boolean {
        val repo = sitePrices ?: return false
        if (domain.isBlank() || SitePrices.isMarketplace(domain) || !openForAi(repo, domain)) return false
        if (domain in unsent) return true
        val time = now()
        val dayStart = Instant.ofEpochMilli(time).atZone(zone()).toLocalDate().atStartOfDay(zone()).toInstant().toEpochMilli()
        return repo.tryReserveAiCheck(domain, time, dayStart)
    }

    private suspend fun putRange(link: LinkItem, answer: AiAnswer) {
        val repo = sitePrices ?: return
        val min = answer.shopMin ?: return
        val max = answer.shopMax ?: return
        val currency = PriceText.displaySymbol(answer.shopCurrency) ?: return
        val domain = domainOf(link)
        if (domain.isBlank() || !(min > 0 && min <= max && max.isFinite()) || !openForAi(repo, domain)) return
        repo.put(SitePriceRange(domain, min, max, currency, RangeSource.AI, approximate = true, updatedAt = now()))
    }

    private fun needsCreator(link: LinkItem) =
        link.category == LinkCategory.SOCIAL && link.creatorId == null && link.creatorName == null &&
            CreatorResolver.supports(UrlUtils.socialAppFor(link.url)) &&
            CreatorResolver.resolveLocal(link.url, null) == null // the address names the creator: the resolver's job

    private suspend fun putCreator(link: LinkItem, answer: AiAnswer) {
        val repo = creators ?: return
        if (!needsCreator(link)) return
        val platform = UrlUtils.socialAppFor(link.url) ?: return
        val handle = answer.creatorHandle ?: return
        // Fits the platform: its profile address must name the same account (length, characters, reserved words).
        val found = CreatorResolver.resolveLocal(CreatorResolver.profileUrlFor(platform, handle), null)
            ?.takeIf { it.handle.equals(handle, ignoreCase = true) } ?: return
        if (repo.get(found.id) == null) { // a known creator keeps what was read from the platform
            repo.upsert(found.copy(displayName = TextSafety.clean(answer.creatorName, 80).ifEmpty { null }))
        }
        links.mutate(link.id) { if (it.creatorId != null || it.creatorName != null) null else it.copy(creatorId = found.id) }
    }
}
