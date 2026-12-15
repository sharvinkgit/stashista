package com.stashista.feature.websites

import com.stashista.core.model.CategoryMenu
import com.stashista.core.model.CategoryOption
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkMatcher
import com.stashista.core.model.LinkSort
import com.stashista.core.model.Measure
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.RangeFilter
import com.stashista.core.model.SitePriceRange
import com.stashista.core.model.SiteNames
import com.stashista.core.model.StepRange
import com.stashista.core.model.StepScale
import com.stashista.core.ui.filterBySubfolder
import com.stashista.core.ui.sortLinks
import com.stashista.core.ui.subfolderOptions

/** Pure rules of the Websites tab (PARITY F14 to F17b). No Android in here, so they are plain unit tests. */

/** F17b: no price sorts here, a shop has a range and not a price. */
internal val WebsiteSorts = listOf(LinkSort.NEWEST, LinkSort.OLDEST, LinkSort.TITLE, LinkSort.DOMAIN)

internal const val KEY_ALL = "all"
internal const val KEY_SOCIAL = "social"
private fun folderKey(path: String) = "f:" + path.lowercase()

/** What the user chose on the screen. Prices are values, not positions (PLAN section 6). */
internal data class Filters(
    val query: String = "",
    val sort: LinkSort = LinkSort.NEWEST,
    val menuKey: String = KEY_ALL,
    val low: Double? = null, // null = the low handle was never moved off full range
    val high: Double? = null, // null = the high handle sits at the end
    val currency: String? = null,
)

/** [hiddenOtherCurrency]: links in another currency, hidden once a handle moved (FIX-15). */
internal class SiteView(val sites: List<LinkItem>, val menu: CategoryMenu, val price: RangeFilter?, val hiddenOtherCurrency: Int = 0)

/** F16: the range of a shop, found with or without "www.". */
internal fun siteRangeFor(ranges: Map<String, SitePriceRange>, domain: String): SitePriceRange? {
    if (domain.isBlank()) return null
    val key = domain.trim().lowercase()
    return ranges[key] ?: ranges[key.removePrefix("www.")] ?: ranges["www.$key"]
}

/** F16: "₹99–₹15K", "~" in front when approximate. One value when both ends read the same. */
internal fun rangeBadge(range: SitePriceRange): String {
    fun one(v: Double): String {
        val n = PriceDisplay.short(v)
        val c = range.currency.orEmpty()
        return when {
            c.isEmpty() -> n
            c.length <= 2 || c.endsWith("$") -> c + n
            else -> "$c $n"
        }
    }
    val body = if (range.min >= range.max || PriceDisplay.short(range.min) == PriceDisplay.short(range.max)) one(range.max)
    else one(range.min) + "–" + one(range.max)
    return if (range.approximate) "~$body" else body
}

/**
 * F14: "all", a "Social" entry when there are social links, then one entry per `Websites/<domain>` folder, fullest first.
 * The labels of "all" and "social" are empty: the screen puts its own words in. A chosen entry that is gone falls back to All.
 */
internal fun websitesMenu(links: List<LinkItem>, selectedKey: String): CategoryMenu {
    val folders = subfolderOptions(FolderNormalizer.ROOT_WEBSITES, links)
    val clashes = SiteNames.ambiguous(folders.map { it.name })
    val social = links.count { it.category == LinkCategory.SOCIAL }
    val options = buildList {
        add(CategoryOption(KEY_ALL, "", links.size))
        if (social > 0) add(CategoryOption(KEY_SOCIAL, "", social, folderPath = FolderNormalizer.ROOT_SOCIAL))
        folders.forEach { add(CategoryOption(folderKey(it.path), if (it.name in clashes) it.name else SiteNames.nameOf(it.name), it.count, it.path)) }
    }
    return CategoryMenu(options, selectedKey.takeIf { k -> options.any { it.key == k } } ?: KEY_ALL)
}

/** The handles for saved values: an end handle stays at the end, others go to the nearest stop. */
internal fun rangeOf(stops: List<Double>, low: Double?, high: Double?): StepRange {
    if (low == null) return StepRange(stops)
    val last = stops.lastIndex
    var l = StepScale.nearestIndex(stops, low)
    var h = if (high == null) last else StepScale.nearestIndex(stops, high)
    if (l >= h) { if (h == last) l = h - 1 else h = l + 1 }
    return StepRange(stops, l, h)
}

/** F14 to F17: what the tab shows for the library [all], the cached shop [ranges] and the user's [filters]. */
internal fun siteView(all: List<LinkItem>, ranges: Map<String, SitePriceRange>, filters: Filters): SiteView {
    val menu = websitesMenu(all, filters.menuKey)
    val chosen = menu.options.first { it.key == menu.selectedKey }
    val inCategory = when (chosen.key) {
        KEY_ALL -> all
        KEY_SOCIAL -> all.filter { it.category == LinkCategory.SOCIAL }
        else -> filterBySubfolder(all, chosen.folderPath)
    }
    val matches = LinkMatcher.of(filters.query, LinkMatcher.Scope.WEBSITES)
    val sorted = sortLinks(inCategory.filter(matches), filters.sort)

    // Only websites have a shop range, never social links. The scale covers the whole tab, so searching does not move it.
    val rangeByLink = HashMap<Long, SitePriceRange>()
    for (link in all) if (link.category == LinkCategory.WEBSITE) siteRangeFor(ranges, link.domain)?.let { rangeByLink[link.id] = it }
    val currencies = StepRange.currencies(rangeByLink.values.map { it.currency })
    val currency = filters.currency?.takeIf { it in currencies } ?: currencies.firstOrNull()
    val top = rangeByLink.values.filter { it.currency == currency }.maxOfOrNull { it.max } ?: 0.0
    val scale = StepRange.of(top)
    val range = scale?.let { rangeOf(it.stops, filters.low, filters.high) }

    val result = if (range == null || range.isFull) null else StepRange.filter(sorted, range, currency) { link ->
        rangeByLink[link.id]?.let { Measure(it.min, it.max, it.currency) }
    }
    return SiteView(result?.items ?: sorted, menu, scale?.let { RangeFilter(range ?: it, currency, currencies) }, result?.hiddenOtherCurrency ?: 0)
}

/** F18: the shops on screen whose range is worth looking up. */
internal fun shopDomains(sites: List<LinkItem>): List<String> =
    sites.filter { it.category == LinkCategory.WEBSITE && it.domain.isNotBlank() }.map { it.domain }.toSortedSet().toList()
