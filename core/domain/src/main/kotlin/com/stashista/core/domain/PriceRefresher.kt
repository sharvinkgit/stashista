package com.stashista.core.domain

import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiJobs
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.PriceService
import com.stashista.core.model.PriceText
import com.stashista.core.model.RefreshState
import com.stashista.core.model.SafeLog
import com.stashista.core.model.UrlUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Re-reads the price, original price and stock of products (PARITY G11): the scraper first, then, only when the
 * caller supplied [ai] and AI is ready, the PRICE job on the page text, [AI_GROUP] products per request. When AI has to wait
 * (a limit, no key, offline) this run asks it no more; the pages are still read. One run at a time, [pauseMillis] between pages,
 * and a known price is never cleared when nothing new is found. Pages go through [HostThrottle]; a host that answered
 * 429 or 403 rests, so the rest of its products fail quickly instead of hammering it.
 *
 * Runs in the [scope] it was given (FIX-12), so stopping the scope stops the run. The row is changed with `mutate`
 * (FIX-03): a value the user changed meanwhile is read again and kept.
 */
class PriceRefresher(
    private val scope: CoroutineScope,
    private val links: LinkRepository,
    private val scraper: Scraper,
    private val throttle: HostThrottle,
    private val ai: AiJobs? = null,
    private val pauseMillis: Long = 700,
) {
    private val _state = MutableStateFlow(RefreshState())
    val state: StateFlow<RefreshState> = _state.asStateFlow()
    private val running = AtomicBoolean(false)

    /** [linkIds] null = every product without a price. False when a run is already going. */
    fun refresh(linkIds: Collection<Long>?): Boolean {
        if (!running.compareAndSet(false, true)) return false
        _state.value = RefreshState(running = true)
        scope.launch {
            try {
                run(linkIds?.distinct() ?: links.observeAll().first()
                    .filter { it.category == LinkCategory.PRODUCT && it.price.isNullOrBlank() }.map { it.id })
            } finally {
                running.set(false)
                _state.update { it.copy(running = false) }
            }
        }
        return true
    }

    private suspend fun run(ids: List<Long>) {
        _state.value = RefreshState(running = true, total = ids.size)
        val changed = HashSet<Long>()
        val forAi = ArrayList<Asking>()
        var aiMayBeAsked = ai != null
        for ((index, id) in ids.withIndex()) {
            if (index > 0) delay(pauseMillis)
            quietly { if (refreshOne(id) { if (aiMayBeAsked) forAi += it }) changed += id }
            if (forAi.size == AI_GROUP || (index == ids.lastIndex && forAi.isNotEmpty())) {
                val group = forAi.toList()
                forAi.clear()
                quietly { aiMayBeAsked = askAi(group, changed) }
            }
            _state.update { it.copy(done = index + 1, updated = changed.size) }
        }
    }

    /** One product or group that fails never stops the run. */
    private suspend fun quietly(step: suspend () -> Unit) = try {
        step()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        SafeLog.w("prices", "price check failed")
    }

    /** A product whose page showed no price to the rules, and the price it had when the page was read. */
    private class Asking(val item: AiItem, val oldPrice: String?)

    /** One request for the [group]. False when AI must not be asked again in this run. */
    private suspend fun askAi(group: List<Asking>, changed: MutableSet<Long>): Boolean {
        if (ai == null || !ai.ready.first()) return false
        val batch = ai.run(AiJob.PRICE, group.map { it.item }, emptyList())
        for (asked in group) {
            val answer = batch.answers[asked.item.linkId] ?: continue
            val price = answer.price?.let { PriceText.parse(it) } ?: continue // an answer is untrusted text until it parses as a price
            val original = answer.originalPrice?.let { PriceText.parse(it) }
            // A price typed by the user while the group was filling wins over the guess.
            if (store(asked.item.linkId, price, original, answer.soldOut, answer.priceApprox) { it.price == asked.oldPrice }) changed += asked.item.linkId
        }
        return batch.stop == null
    }

    /** True when the stored row changed. Links that are gone, or cannot be products, count as not changed. */
    private suspend fun refreshOne(id: Long, askAi: (Asking) -> Unit): Boolean {
        val link = links.get(id) ?: return false
        if (!link.mayBeRead() || link.category != LinkCategory.PRODUCT || !Classifier.canBeProduct(link.url)) return false
        val host = UrlUtils.hostOf(link.url) ?: return false
        val read = when (val out = throttle.run(host) { scraper.scrape(link.url) }) {
            null -> return false // the host is resting
            is ScrapeOutcome.Failed -> {
                if (out.failed.status == 429 || out.failed.status == 403) throttle.block(host, HOST_PAUSE_MS)
                return false
            }
            is ScrapeOutcome.Read -> {
                if (out.status == 429 || out.status == 403) throttle.block(host, HOST_PAUSE_MS)
                if (out.status == 429 || (out.status ?: 0) >= 500) return false
                out.result
            }
        }
        if (read.price == null && !read.pageText.isNullOrBlank()) {
            askAi(
                Asking(
                    AiItem(
                        linkId = id, canonicalKey = link.canonicalKey, url = link.url.substringBefore('#').substringBefore('?'),
                        title = read.title ?: link.title, description = read.description.orEmpty(), text = read.pageText.orEmpty(),
                        category = link.category, folders = listOf(link.folderPath),
                    ),
                    link.price,
                ),
            )
        }
        return store(id, read.price, read.originalPrice, if (read.price != null || read.soldOut) read.soldOut else null, approx = false)
    }

    /** Null values keep what is stored. The row is left alone when [onlyIf] says no. */
    private suspend fun store(id: Long, price: String?, original: String?, soldOut: Boolean?, approx: Boolean, onlyIf: (LinkItem) -> Boolean = { true }): Boolean {
        var changed = false
        links.mutate(id) { cur ->
            val newPrice = price ?: cur.price
            val newOriginal = if (price != null) original?.takeIf { PriceText.isHigher(it, price) } else cur.originalPrice
            val newSold = soldOut ?: cur.soldOut
            val newApprox = if (price != null) approx else cur.priceApprox
            changed = onlyIf(cur) &&
                (newPrice != cur.price || newOriginal != cur.originalPrice || newSold != cur.soldOut || newApprox != cur.priceApprox)
            if (changed) cur.copy(price = newPrice, originalPrice = newOriginal, soldOut = newSold, priceApprox = newApprox) else null
        }
        return changed
    }

    private companion object {
        // v1.2 had no pause here (it never asked the throttle); 5 minutes is the value the save pipeline uses for the same answers.
        const val HOST_PAUSE_MS = 5 * 60_000L
        const val AI_GROUP = 5
    }
}

/** What screens hold: product prices and shop ranges behind the one [PriceService] of the contract. */
class DefaultPriceService(private val refresher: PriceRefresher, private val shops: SitePrices) : PriceService {
    override val state: StateFlow<RefreshState> get() = refresher.state
    override fun refresh(linkIds: Collection<Long>?) = refresher.refresh(linkIds)
    override fun refreshShopRangesSoon(domains: Collection<String>) = shops.refreshSoon(domains)
}
