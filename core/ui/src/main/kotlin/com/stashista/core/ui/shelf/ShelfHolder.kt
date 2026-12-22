package com.stashista.core.ui.shelf

import androidx.lifecycle.SavedStateHandle
import com.stashista.core.model.AppServices
import com.stashista.core.model.Creator
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.PriceText
import com.stashista.core.model.StepRange
import com.stashista.core.model.shelf.Choice
import com.stashista.core.model.shelf.CreatorRef
import com.stashista.core.model.shelf.Facet
import com.stashista.core.model.shelf.Group
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.ShelfFilter
import com.stashista.core.model.shelf.ShelfList
import com.stashista.core.model.shelf.ShelfQuery
import com.stashista.core.model.shelf.ShelfSort
import com.stashista.core.model.shelf.Shelves
import com.stashista.core.ui.asLoad
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** Where a list is scrolled to: the first visible item and how far it is scrolled past. */
data class ScrollPlace(val index: Int = 0, val offset: Int = 0)

/** What the price box needs: the stops of every product in [currency], and the currencies in use. */
data class PriceStops(val stops: List<Double> = emptyList(), val currency: String? = null, val currencies: List<String> = emptyList())

/**
 * The state of one list (Videos, Shopping or Others): its filter, sort, source, tag and scroll place. It saves itself
 * in [saved] under its shelf's name, so one handle can carry all three. Call it from the main thread; the list work
 * runs on [dispatcher].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShelfHolder(
    private val services: AppServices,
    val shelf: Shelf,
    private val saved: SavedStateHandle,
    scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    /** The facet behind the source chips. */
    val sourceFacet: Facet = if (shelf == Shelf.SHOPPING) Facet.SHOP else Facet.APP

    private val key = "shelf.${shelf.name}"
    private val state: HashMap<String, Any?> = saved[key] ?: HashMap()

    private var before: ShelfFilter? = state.map("before")?.let(::decode) // the filter a tapped tag replaced
    private val _filter = MutableStateFlow(
        state.map("filter")?.let(::decode)
            ?: ShelfFilter(
                sort = services.settings.settings.value?.videoSort?.takeIf { shelf == Shelf.VIDEOS } ?: ShelfSort.NEWEST,
            ),
    )
    val filter: StateFlow<ShelfFilter> = _filter.asStateFlow()

    private val _tag = MutableStateFlow(state["tag"] as? String)

    /** The tapped tag, shown as a chip with an X; null without one. */
    val tag: StateFlow<String?> = _tag.asStateFlow()

    var place: ScrollPlace = ScrollPlace(state["index"] as? Int ?: 0, state["offset"] as? Int ?: 0)
        private set

    private class Library(val links: List<LinkItem>, val creatorOf: (LinkItem) -> CreatorRef?)

    private val tries = MutableStateFlow(0)

    private val library: StateFlow<Load<Library>> = tries
        .flatMapLatest {
            combine(services.links.observeAll(), services.creators.observeAll()) { links, creators ->
                Library(links, creatorLookup(creators))
            }.flowOn(dispatcher).asLoad()
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(KEEP_MILLIS), Load.Loading)

    val list: StateFlow<Load<ShelfList>> = combine(library, _filter) { load, f ->
        when (load) {
            is Load.Ready -> Load.Ready(ShelfQuery.list(load.value.links, shelf, f, load.value.creatorOf))
            is Load.Failed -> load
            Load.Loading -> Load.Loading
        }
    }.flowOn(dispatcher).stateIn(scope, SharingStarted.WhileSubscribed(KEEP_MILLIS), Load.Loading)

    private val ready = library.filterIsInstance<Load.Ready<Library>>()

    private fun <T> ask(question: Library.(ShelfFilter) -> T): Flow<T> =
        combine(ready, _filter) { load, f -> load.value.question(f) }.distinctUntilChanged().flowOn(dispatcher)

    /** Rows of one filter's sheet, each with how many it would give. */
    fun choices(facet: Facet): Flow<List<Choice>> = ask { ShelfQuery.choices(links, shelf, it, facet, creatorOf) }

    /** Source chips, tiles and creator rows. The filter does not apply. */
    fun groups(by: Facet): Flow<List<Group>> = ask { ShelfQuery.groups(links, shelf, by, creatorOf) }

    /** How many links in the other lists match the search. */
    val elsewhere: Flow<Map<Shelf, Int>> = ask { ShelfQuery.elsewhere(links, shelf, it.query, creatorOf) }

    val prices: Flow<PriceStops> = ask { f ->
        val here = links.filter { Shelves.of(it) == shelf }
        val currencies = StepRange.currencies(here.map { PriceText.currencyOf(it.price) })
        val currency = f.currency ?: currencies.firstOrNull()
        val amounts = here.mapNotNull { link ->
            PriceText.amountOf(link.price)?.takeIf { PriceText.currencyOf(link.price).let { it == null || it == currency } }
        }
        PriceStops(ShelfQuery.priceStops(amounts), currency, currencies)
    }

    /** After [Load.Failed]. */
    fun retry() {
        tries.value++
    }

    /** Any change to the filter; the list starts at the top again. */
    fun update(change: (ShelfFilter) -> ShelfFilter) {
        val next = change(_filter.value).let { it.copy(query = it.query.take(MAX_QUERY)) }
        if (next == _filter.value) return
        _filter.value = next
        place = ScrollPlace()
        save()
    }

    val source: String? get() = _filter.value.picks[sourceFacet]?.singleOrNull()

    /** A source chip; null is "All". */
    fun setSource(name: String?) = update {
        it.copy(picks = if (name == null) it.picks - sourceFacet else it.picks + (sourceFacet to setOf(name)))
    }

    /** A tick box of a filter sheet. */
    fun toggle(facet: Facet, value: String) = update {
        val old = it.picks[facet].orEmpty()
        val new = if (value in old) old - value else old + value
        it.copy(picks = if (new.isEmpty()) it.picks - facet else it.picks + (facet to new))
    }

    /** "Clear all": keeps the search, the sort and the currency. */
    fun clearAll() {
        dropTag()
        update { ShelfFilter(query = it.query, sort = it.sort, currency = it.currency) }
        save()
    }

    /** The switch changed: filters and tag go, source and sort stay. */
    fun switched() {
        dropTag()
        update { f ->
            ShelfFilter(sort = f.sort, currency = f.currency, query = f.query, picks = f.picks.filterKeys { it == sourceFacet })
        }
        save()
    }

    /** Takes [filter] from another page. A single tag in it shows as the tag chip. */
    fun open(filter: ShelfFilter) {
        dropTag()
        val only = filter.picks[Facet.TAGS]?.singleOrNull()
        if (only != null) {
            before = filter.copy(picks = filter.picks - Facet.TAGS)
            state["index_before"] = 0
            state["offset_before"] = 0
            _tag.value = only
        }
        _filter.value = filter.copy(query = filter.query.take(MAX_QUERY))
        place = ScrollPlace()
        save()
    }

    /** A tapped tag replaces the other filters; [from] is where the list was, for [removeTag]. */
    fun pickTag(tag: String, from: ScrollPlace) {
        if (before == null) {
            before = _filter.value
            state["index_before"] = from.index
            state["offset_before"] = from.offset
        }
        _tag.value = tag
        update { f ->
            ShelfFilter(
                query = f.query, sort = f.sort, currency = f.currency,
                picks = f.picks.filterKeys { it == sourceFacet } + (Facet.TAGS to setOf(tag)),
            )
        }
        save()
    }

    /** Brings back the filters from before the tag and returns where to scroll to. */
    fun removeTag(): ScrollPlace {
        val old = before ?: return place
        val back = ScrollPlace(state["index_before"] as? Int ?: 0, state["offset_before"] as? Int ?: 0)
        dropTag()
        update { old.copy(sort = it.sort, query = it.query) } // words typed while the tag was on stay
        keepPlace(back)
        return back
    }

    /** The screen reports where it is scrolled to. */
    fun keepPlace(now: ScrollPlace) {
        place = now
        save()
    }

    private fun dropTag() {
        before = null
        _tag.value = null
    }

    private fun save() {
        state["filter"] = encode(_filter.value)
        state["before"] = before?.let(::encode)
        state["tag"] = _tag.value
        state["index"] = place.index
        state["offset"] = place.offset
        saved[key] = state
    }

    private companion object {
        const val KEEP_MILLIS = 5_000L
        const val MAX_QUERY = 200 // saved state has a size limit
    }
}

/**
 * Who made a link: the typed name, else the saved creator; creators joined as one person share a key and a name.
 */
fun creatorLookup(creators: List<Creator>): (LinkItem) -> CreatorRef? {
    val byId = creators.associateBy { it.id }
    val people = creators.filter { it.personId != null }.sortedBy { it.id }.groupBy { it.personId }
        .mapValues { (_, same) -> same.firstNotNullOfOrNull { it.displayName?.takeIf(String::isNotBlank) } ?: same.first().handle }
    return { link ->
        val typed = link.creatorName?.trim().orEmpty()
        val creator = link.creatorId?.let(byId::get)
        when {
            typed.isNotEmpty() -> CreatorRef("name:${typed.lowercase(Locale.ROOT)}", typed)
            creator != null -> creator.personId?.let { CreatorRef("person:$it", people.getValue(it)) }
                ?: CreatorRef(creator.id, creator.displayName?.takeIf(String::isNotBlank) ?: creator.handle)
            else -> link.creatorId?.let { CreatorRef(it, it.substringAfter(':')) }
        }
    }
}

// Saved state takes plain serializable values only.
internal fun encode(f: ShelfFilter): HashMap<String, Any?> = hashMapOf(
    "query" to f.query,
    "sort" to f.sort.name,
    "picks" to HashMap(f.picks.entries.associate { it.key.name to ArrayList(it.value) }),
    "favourites" to f.favourites,
    "unseen" to f.unseen,
    "short" to f.short,
    "min" to f.minPrice,
    "max" to f.maxPrice,
    "currency" to f.currency,
)

@Suppress("UNCHECKED_CAST")
internal fun decode(m: Map<String, Any?>) = ShelfFilter(
    query = m["query"] as? String ?: "",
    sort = ShelfSort.entries.find { it.name == m["sort"] } ?: ShelfSort.NEWEST,
    picks = (m["picks"] as? Map<String, List<String>>).orEmpty().entries.mapNotNull { (name, values) ->
        Facet.entries.find { it.name == name }?.let { it to values.toSet() }
    }.toMap(),
    favourites = m["favourites"] == true,
    unseen = m["unseen"] == true,
    short = m["short"] == true,
    minPrice = m["min"] as? Double,
    maxPrice = m["max"] as? Double,
    currency = m["currency"] as? String,
)

@Suppress("UNCHECKED_CAST")
private fun Map<String, Any?>.map(name: String): Map<String, Any?>? = this[name] as? Map<String, Any?>
