package com.stashista.feature.websites

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.Load
import com.stashista.core.model.Measure
import com.stashista.core.model.Outcome
import com.stashista.core.model.RangeFilter
import com.stashista.core.model.SitePriceRange
import com.stashista.core.model.StepRange
import com.stashista.core.model.shelf.Facet
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.ShelfList
import com.stashista.core.ui.shelf.ShelfHolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** As `Shelves.sourceOf` names them. */
internal const val TYPE_WEBSITES = "Websites"

private const val LOW = "shopLow"
private const val HIGH = "shopHigh"
private const val CURRENCY = "shopCurrency"

/** What the list shows. [badges] is each website's shop range; [price] is null while no range is known. */
internal data class OthersView(
    val list: ShelfList,
    val badges: Map<Long, String> = emptyMap(),
    val price: RangeFilter? = null,
    val hiddenOtherCurrency: Int = 0,
)

/**
 * F17: puts the shop price range on top of [list]. The scale covers all [websites], so searching does not move it.
 * The handles only hide things while [apply]; then links with an unknown range or another currency are hidden.
 */
internal fun shopView(
    list: ShelfList,
    websites: List<LinkItem>,
    ranges: Map<String, SitePriceRange>,
    low: Double?,
    high: Double?,
    currency: String?,
    apply: Boolean,
): OthersView {
    val known = HashMap<Long, SitePriceRange>()
    for (link in websites) siteRangeFor(ranges, link.domain)?.let { known[link.id] = it }
    val currencies = StepRange.currencies(known.values.map { it.currency })
    val chosen = currency?.takeIf { it in currencies } ?: currencies.firstOrNull()
    val top = known.values.filter { it.currency == chosen }.maxOfOrNull { it.max } ?: 0.0
    val range = StepRange.of(top)?.let { rangeOf(it.stops, low, high) }
    val result = if (!apply || range == null || range.isFull) null else StepRange.filter(list.items, range, chosen) { link ->
        known[link.id]?.let { Measure(it.min, it.max, it.currency) }
    }
    return OthersView(
        if (result == null) list else list.copy(items = result.items),
        known.mapValues { rangeBadge(it.value) },
        range?.let { RangeFilter(it, chosen, currencies) },
        result?.hiddenOtherCurrency ?: 0,
    )
}

internal class WebsitesViewModel(private val services: AppServices, private val saved: SavedStateHandle) : ViewModel() {
    val holder = ShelfHolder(services, Shelf.OTHERS, saved, viewModelScope)

    private fun <T> Flow<T>.held(start: T) =
        catch { emit(start) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), start)

    /** Every item by type, filters aside. Null until the library is read. */
    private val types = holder.groups(Facet.APP)
    val empty = types.map<_, Boolean?> { it.isEmpty() }.held(null)

    private val handles = combine(
        saved.getStateFlow<Double?>(LOW, null),
        saved.getStateFlow<Double?>(HIGH, null),
        saved.getStateFlow<String?>(CURRENCY, null),
    ) { low, high, currency -> Triple(low, high, currency) }

    val view: StateFlow<Load<OthersView>> = combine(
        holder.list,
        types,
        services.sitePrices.observeAll().catch { emit(emptyMap()) },
        handles,
        combine(holder.filter, holder.tag) { filter, tag -> tag == null && filter.picks[Facet.APP] == setOf(TYPE_WEBSITES) },
    ) { load, groups, ranges, (low, high, currency), apply ->
        when (load) {
            is Load.Ready -> Load.Ready(
                shopView(
                    load.value,
                    groups.firstOrNull { it.name == TYPE_WEBSITES }?.links.orEmpty(),
                    ranges, low, high, currency, apply,
                ),
            )
            is Load.Failed -> load
            Load.Loading -> Load.Loading
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Load.Loading)

    /** F18: the shops in the list, whose ranges are worth looking up. */
    val shopDomains: Flow<List<String>> = view.map { load ->
        (load as? Load.Ready)?.value?.list?.items.orEmpty()
            .filter { it.kind == LinkKind.LINK && it.domain.isNotBlank() }.map { it.domain }.toSortedSet().toList()
    }

    val waiting = services.pending.observeCount().held(0)
    val problem = MutableStateFlow<Failure?>(null)
    val dismissedNotice = MutableStateFlow<Long?>(null)

    /** Full range clears it. */
    fun setRange(range: StepRange?) {
        saved[LOW] = range?.takeUnless { it.isFull }?.let { it.stops[it.low] }
        saved[HIGH] = range?.takeIf { it.high < it.stops.lastIndex }?.let { it.stops[it.high] }
    }

    // A new currency has its own stops, so the range starts again at full.
    fun setCurrency(currency: String) {
        saved[CURRENCY] = currency
        setRange(null)
    }

    fun setType(name: String?) {
        holder.setSource(name)
        // "Not read yet" is only offered for websites, so it must not stay on unseen.
        if (name != TYPE_WEBSITES) holder.update { it.copy(unseen = false) }
    }

    fun clearAll() {
        holder.clearAll()
        setRange(null)
    }

    /** Opens the page, map, dialler, email or file, and marks it as read. */
    fun open(link: LinkItem) = launchSafely {
        val outcome = services.opener.openItem(link)
        if (outcome is Outcome.Failed) {
            problem.value = outcome.reason
        } else {
            services.links.setSeen(listOf(link.id), System.currentTimeMillis())
        }
    }

    fun favourite(link: LinkItem) = launchSafely { services.links.setFavourite(listOf(link.id), !link.favourite) }

    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem.value = Failure.STORAGE
            }
        }
    }
}
