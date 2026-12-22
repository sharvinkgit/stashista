package com.stashista.core.model.shelf

import com.stashista.core.model.LinkItem
import com.stashista.core.model.PriceText
import com.stashista.core.model.SiteNames
import com.stashista.core.model.StepRange
import java.util.Locale

object ShelfQuery {
    private const val NO_CREATOR = "Creator not known"
    private const val NO_BRAND = "Brand not known"
    private const val NO_LENGTH = "Length not known"
    private val UNKNOWN = setOf(NO_CREATOR, NO_BRAND, NO_LENGTH)
    private val LENGTHS = listOf("Under 1 minute", "1 to 5 minutes", "5 to 20 minutes", "Over 20 minutes", NO_LENGTH)
    private const val MAX_PRICE = 1_000_000_000.0 // PriceText reads nothing higher
    private val NEWEST = compareByDescending<LinkItem> { it.createdAt }.thenByDescending { it.id }

    fun list(all: List<LinkItem>, shelf: Shelf, f: ShelfFilter, creatorOf: (LinkItem) -> CreatorRef?): ShelfList {
        val query = Query(all, shelf, f, creatorOf)
        val ranged = f.minPrice != null || f.maxPrice != null
        val byPrice = f.sort == ShelfSort.PRICE_LOW || f.sort == ShelfSort.PRICE_HIGH
        var hidden = 0
        val items = sorted(all, f.sort, if (byPrice) query.currency else null).filter { link ->
            if (Shelves.of(link) != shelf || !query.passesFilters(link)) return@filter false
            if (!ranged) return@filter true
            val price = PriceText.amountOf(link.price) ?: return@filter false
            if (!query.inCurrency(link)) {
                hidden++
                false
            } else {
                query.inRange(price)
            }
        }
        val unknownFrom = when (f.sort) {
            ShelfSort.LONGEST, ShelfSort.SHORTEST -> items.indexOfFirst { lengthOf(it) == null }
            ShelfSort.PRICE_LOW, ShelfSort.PRICE_HIGH -> items.indexOfFirst { PriceText.amountOf(it.price) == null }
            else -> -1
        }
        return ShelfList(items, unknownFrom.takeIf { it >= 0 }, hidden)
    }

    /** The counts ignore the picks of [facet] itself. */
    fun choices(
        all: List<LinkItem>,
        shelf: Shelf,
        f: ShelfFilter,
        facet: Facet,
        creatorOf: (LinkItem) -> CreatorRef?,
    ): List<Choice> {
        val query = Query(all, shelf, f, creatorOf)
        val counts = HashMap<String, Int>()
        for (link in all) {
            if (Shelves.of(link) != shelf || !query.passesFilters(link, skip = facet) || !query.passesPrice(link)) continue
            for (value in query.values(link, facet)) counts[value] = (counts[value] ?: 0) + 1
        }
        // A ticked choice stays, so that it can be unticked.
        f.picks[facet]?.forEach { if (it !in counts) counts[it] = 0 }
        return counts.map { Choice(it.key, it.value) }.sortedWith(
            compareBy<Choice> { it.value in UNKNOWN }
                .thenBy { if (facet == Facet.LENGTH) LENGTHS.indexOf(it.value) else -it.count }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.value },
        )
    }

    /** Fullest first, "not known" last. */
    fun groups(all: List<LinkItem>, shelf: Shelf, by: Facet, creatorOf: (LinkItem) -> CreatorRef?): List<Group> {
        val query = Query(all, shelf, ShelfFilter(), creatorOf)
        val names = HashMap<String, String>()
        val links = HashMap<String, MutableList<LinkItem>>()
        fun add(key: String, name: String, link: LinkItem) {
            names.getOrPut(key) { name }
            links.getOrPut(key) { mutableListOf() }.add(link)
        }
        for (link in sorted(all, ShelfSort.NEWEST, null)) {
            if (Shelves.of(link) != shelf) continue
            if (by == Facet.CREATOR) {
                // By key: two people with one name stay two until the user joins them.
                val creator = creatorOf(link)
                add(creator?.key ?: NO_CREATOR, creator?.name ?: NO_CREATOR, link)
            } else {
                for (value in query.values(link, by)) add(value, value, link)
            }
        }
        return links.map { (key, list) -> names.getValue(key).let { Group(it, it !in UNKNOWN, list) } }
            .sortedWith(
                compareBy<Group> { !it.known }.thenByDescending { it.links.size }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
            )
    }

    /** How many links in the other lists match [query]. */
    fun elsewhere(all: List<LinkItem>, not: Shelf, query: String, creatorOf: (LinkItem) -> CreatorRef?): Map<Shelf, Int> {
        if (query.none { it.isLetterOrDigit() }) return emptyMap()
        val search = Query(all, not, ShelfFilter(query = query), creatorOf)
        val counts = mutableMapOf<Shelf, Int>()
        for (link in all) {
            val shelf = Shelves.of(link)
            if (shelf != null && shelf != not && search.matchesWords(link)) counts[shelf] = (counts[shelf] ?: 0) + 1
        }
        return counts
    }

    /** The `maxPrice` for "Under [limit]": the range includes its ends, "under" does not. */
    fun priceUnder(limit: Double): Double = Math.nextDown(limit)

    /** Cheapest to dearest, in the steps of REDESIGN 5.2. */
    fun priceStops(prices: List<Double>): List<Double> {
        val known = prices.filter { it in 0.0..MAX_PRICE }
        val min = known.minOrNull() ?: return emptyList()
        val max = known.max()
        val stops = mutableListOf(min)
        var at = 0.0
        while (at < max) {
            if (at > min) stops += at
            at += when {
                at < 1_000 -> 50
                at < 2_000 -> 100
                at < 5_000 -> 250
                at < 10_000 -> 500
                at < 50_000 -> 2_500
                else -> 10_000
            }
        }
        if (max > min) stops += max
        return stops
    }

    private class Sorted(val source: List<LinkItem>, val sort: ShelfSort, val currency: String?, val items: List<LinkItem>)

    @Volatile
    private var last: Sorted? = null

    /** The whole library is sorted once, so that typing costs one pass. Lists from the repository are never changed in place. */
    private fun sorted(all: List<LinkItem>, sort: ShelfSort, currency: String?): List<LinkItem> {
        last?.let { if (it.source === all && it.sort == sort && it.currency == currency) return it.items }
        val items = when (sort) {
            ShelfSort.NEWEST -> all.sortedWith(NEWEST)
            ShelfSort.OLDEST -> all.sortedWith(NEWEST.reversed())
            ShelfSort.LONGEST -> all.sortedWith(compareByDescending<LinkItem> { lengthOf(it) ?: -1 }.then(NEWEST))
            ShelfSort.SHORTEST -> all.sortedWith(compareBy<LinkItem> { lengthOf(it) ?: Int.MAX_VALUE }.then(NEWEST))
            ShelfSort.NAME -> all.sortedWith(compareBy<LinkItem, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.then(NEWEST))
            ShelfSort.SITE -> {
                val names = HashMap<String, String>()
                val site = { link: LinkItem -> names.getOrPut(link.domain) { SiteNames.nameOf(link.domain) } }
                all.sortedWith(
                    compareBy<LinkItem> { it.domain.isEmpty() } // phone numbers and files have no site
                        .thenBy(String.CASE_INSENSITIVE_ORDER, site)
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
                        .then(NEWEST),
                )
            }
            ShelfSort.PRICE_LOW, ShelfSort.PRICE_HIGH -> byPrice(all, sort == ShelfSort.PRICE_HIGH, currency)
        }
        last = Sorted(all, sort, currency, items)
        return items
    }

    /** The chosen currency, then each other currency (amounts cannot be compared across them), then no price. */
    private fun byPrice(all: List<LinkItem>, dearestFirst: Boolean, currency: String?): List<LinkItem> {
        class Priced(val link: LinkItem) {
            private val value = PriceText.amountOf(link.price)
            val amount = (value ?: 0.0).let { if (dearestFirst) -it else it }
            val other = PriceText.currencyOf(link.price)?.takeIf { it != currency }.orEmpty()
            val rank = if (value == null) 2 else if (other.isEmpty()) 0 else 1
        }
        return all.map(::Priced)
            .sortedWith(compareBy<Priced> { it.rank }.thenBy { it.other }.thenBy { it.amount }.thenBy(NEWEST) { it.link })
            .map { it.link }
    }

    private fun lengthOf(link: LinkItem): Int? = link.durationSec?.takeIf { it > 0 }

    private fun isShort(link: LinkItem): Boolean {
        val app = Shelves.videoApp(link)
        return app == "Instagram" || (app == "YouTube" && "/shorts/" in link.url) || lengthOf(link)?.let { it < 120 } == true
    }

    /** One question about the library. What needs a pass over all links is worked out once, and only if asked. */
    private class Query(
        val all: List<LinkItem>,
        val shelf: Shelf,
        val f: ShelfFilter,
        val creatorOf: (LinkItem) -> CreatorRef?,
    ) {
        private val words = if (f.query.isBlank()) null else WordSearch.of(f.query)

        /** The chosen currency, else the one most prices on this shelf use. */
        val currency: String? by lazy {
            f.currency ?: StepRange.currencies(all.filter { Shelves.of(it) == shelf }.map { PriceText.currencyOf(it.price) })
                .firstOrNull()
        }
        private val types by lazy { TagHints.types.map { it.lowercase(Locale.ROOT) }.toSet() }
        private val occasions by lazy { TagHints.occasions.map { it.lowercase(Locale.ROOT) }.toSet() }

        /** Every brand in the library, by its lower case form. */
        private val brands by lazy {
            val found = HashMap<String, String>()
            for (link in all) {
                val brand = link.brand?.trim().orEmpty()
                if (brand.isNotEmpty()) found.getOrPut(brand.lowercase(Locale.ROOT)) { brand }
            }
            found
        }
        private val longestBrand by lazy { brands.keys.maxOfOrNull { it.length } ?: 0 }

        /** Everything but the price range. */
        fun passesFilters(link: LinkItem, skip: Facet? = null): Boolean =
            (!f.favourites || link.favourite) &&
                (!f.unseen || link.seenAt == null) &&
                (!f.short || isShort(link)) &&
                f.picks.all { (facet, picked) -> facet == skip || picked.isEmpty() || values(link, facet).any { it in picked } } &&
                matchesWords(link)

        fun passesPrice(link: LinkItem): Boolean {
            if (f.minPrice == null && f.maxPrice == null) return true
            val price = PriceText.amountOf(link.price) ?: return false
            return inCurrency(link) && inRange(price)
        }

        fun inCurrency(link: LinkItem): Boolean = PriceText.currencyOf(link.price).let { it == null || it == currency }

        fun inRange(price: Double): Boolean =
            price >= (f.minPrice ?: 0.0) && price <= (f.maxPrice ?: Double.MAX_VALUE)

        fun matchesWords(link: LinkItem): Boolean {
            val words = words ?: return true
            return words(
                buildList {
                    add(link.title)
                    add(link.description)
                    add(link.detail)
                    add(Shelves.sourceOf(link))
                    add(SiteNames.nameOf(link.domain))
                    link.brand?.let(::add)
                    link.creatorName?.let(::add)
                    creatorOf(link)?.let { add(it.name) }
                    val tags = TagNames.of(link)
                    addAll(tags)
                    addAll(tags.mapNotNull(TagNames.shownAs))
                },
            )
        }

        fun values(link: LinkItem, facet: Facet): List<String> = when (facet) {
            Facet.APP, Facet.SHOP -> listOf(Shelves.sourceOf(link))
            Facet.CREATOR -> listOf(creatorOf(link)?.name ?: NO_CREATOR)
            Facet.BRAND -> listOf(brandOf(link))
            Facet.TAGS -> TagNames.of(link)
            Facet.TYPE -> TagNames.of(link).filter { it.lowercase(Locale.ROOT) in types }
            Facet.OCCASION -> TagNames.of(link).filter { it.lowercase(Locale.ROOT) in occasions }
            Facet.MORE_TAGS -> TagNames.of(link).filter { it.lowercase(Locale.ROOT).let { tag -> tag !in types && tag !in occasions } }
            Facet.LENGTH -> listOf(
                lengthOf(link).let {
                    when {
                        it == null -> NO_LENGTH
                        it < 60 -> LENGTHS[0]
                        it < 300 -> LENGTHS[1]
                        it < 1_200 -> LENGTHS[2]
                        else -> LENGTHS[3]
                    }
                },
            )
            Facet.STOCK -> listOfNotNull(
                if (link.soldOut) "Sold out" else "In stock",
                "Missing price".takeIf { PriceText.amountOf(link.price) == null },
            )
        }

        /** Its own brand, else the longest brand of the library that the name starts with. */
        private fun brandOf(link: LinkItem): String {
            val own = link.brand?.trim().orEmpty()
            if (own.isNotEmpty()) return brands[own.lowercase(Locale.ROOT)] ?: own
            val name = link.title.trimStart()
            for (end in minOf(name.length, longestBrand) downTo 1) {
                if (end < name.length && WordSearch.inWord(name.codePointAt(end))) continue
                brands[name.substring(0, end).lowercase(Locale.ROOT)]?.let { return it }
            }
            return NO_BRAND
        }
    }
}
