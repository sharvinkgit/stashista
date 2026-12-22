package com.stashista.core.domain

import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiJobs
import com.stashista.core.model.LinkCategory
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
 * caller supplied [ai] and AI is ready, the PRICE job on the page text. One run at a time, [pauseMillis] between pages,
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
        for ((index, id) in ids.withIndex()) {
            if (index > 0) delay(pauseMillis)
            val changed = try {
                refreshOne(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SafeLog.w("prices", "price check failed")
                false
            }
            _state.update { it.copy(done = index + 1, updated = it.updated + if (changed) 1 else 0) }
        }
    }

    /** True when the stored row changed. Links that are gone, or cannot be products, count as not changed. */
    private suspend fun refreshOne(id: Long): Boolean {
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
        var price = read.price
        var original = read.originalPrice
        var soldOut: Boolean? = if (read.price != null || read.soldOut) read.soldOut else null
        var approx = false
        if (price == null && ai != null && !read.pageText.isNullOrBlank() && ai.ready.first()) {
            val item = AiItem(
                linkId = id, canonicalKey = link.canonicalKey, url = link.url.substringBefore('#').substringBefore('?'),
                title = read.title ?: link.title, description = read.description.orEmpty(), text = read.pageText.orEmpty(),
                category = link.category, folders = listOf(link.folderPath),
            )
            val answer = ai.run(AiJob.PRICE, listOf(item), emptyList()).answers[id]
            price = answer?.price?.let { PriceText.parse(it) } // an answer is untrusted text until it parses as a price
            if (price != null) {
                original = answer?.originalPrice?.let { PriceText.parse(it) }
                soldOut = answer?.soldOut
                approx = answer?.priceApprox == true
            }
        }
        val found = price
        val foundOriginal = original
        val foundSold = soldOut
        val foundApprox = approx
        var changed = false
        links.mutate(id) { cur ->
            val newPrice = found ?: cur.price
            val newOriginal = if (found != null) foundOriginal?.takeIf { PriceText.isHigher(it, found) } else cur.originalPrice
            val newSold = foundSold ?: cur.soldOut
            val newApprox = if (found != null) foundApprox else cur.priceApprox
            changed = newPrice != cur.price || newOriginal != cur.originalPrice || newSold != cur.soldOut || newApprox != cur.priceApprox
            if (changed) cur.copy(price = newPrice, originalPrice = newOriginal, soldOut = newSold, priceApprox = newApprox) else null
        }
        return changed
    }

    private companion object {
        // v1.2 had no pause here (it never asked the throttle); 5 minutes is the value the save pipeline uses for the same answers.
        const val HOST_PAUSE_MS = 5 * 60_000L
    }
}

/** What screens hold: product prices and shop ranges behind the one [PriceService] of the contract. */
class DefaultPriceService(private val refresher: PriceRefresher, private val shops: SitePrices) : PriceService {
    override val state: StateFlow<RefreshState> get() = refresher.state
    override fun refresh(linkIds: Collection<Long>?) = refresher.refresh(linkIds)
    override fun refreshShopRangesSoon(domains: Collection<String>) = shops.refreshSoon(domains)
}
