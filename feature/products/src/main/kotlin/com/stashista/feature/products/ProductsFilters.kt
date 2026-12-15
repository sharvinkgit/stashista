package com.stashista.feature.products

import com.stashista.core.model.CategoryMenu
import com.stashista.core.model.CategoryOption
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkSort
import com.stashista.core.model.Measure
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.PriceText
import com.stashista.core.model.StockFilter

internal const val KEY_ALL = "all"
internal const val FOLDER_PREFIX = "folder:"
private const val PRODUCTS_ROOT = "${FolderNormalizer.ROOT_SHOPPING}/Products"

/** Products offers these sorts (PARITY F07). Price sorts put products without a price last. */
internal val ProductSorts = listOf(LinkSort.NEWEST, LinkSort.OLDEST, LinkSort.PRICE_LOW, LinkSort.PRICE_HIGH, LinkSort.TITLE)

private fun LinkItem.under(path: String) = folderPath == path || folderPath.startsWith("$path/")

internal fun folderFilter(key: String): (LinkItem) -> Boolean =
    if (key.startsWith(FOLDER_PREFIX)) { val p = key.removePrefix(FOLDER_PREFIX); { l -> l.under(p) } } else { _ -> true }

/** The list button (PARITY F13): All, then each subfolder of Shopping/Products that holds a product. */
internal fun productsMenu(products: List<LinkItem>, selectedKey: String): CategoryMenu {
    val options = mutableListOf(CategoryOption(KEY_ALL, "All products", products.size))
    products.mapNotNull { l ->
        l.folderPath.takeIf { it.startsWith("$PRODUCTS_ROOT/") }?.removePrefix("$PRODUCTS_ROOT/")?.substringBefore('/')
    }.groupingBy { it }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .forEach { (name, n) -> options += CategoryOption(FOLDER_PREFIX + "$PRODUCTS_ROOT/$name", name, n, "$PRODUCTS_ROOT/$name") }
    return CategoryMenu(options, if (options.any { it.key == selectedKey }) selectedKey else KEY_ALL)
}

/** v1.2 stock filter (PARITY F08). */
internal fun StockFilter.matches(link: LinkItem): Boolean = when (this) {
    StockFilter.ALL -> true
    StockFilter.IN_STOCK -> !link.soldOut
    StockFilter.SOLD_OUT -> link.soldOut
    StockFilter.NO_PRICE -> link.price.isNullOrBlank() && link.originalPrice.isNullOrBlank()
}

/** The price a card shows, as a number with its currency; null when it has none above zero. */
internal fun measureOf(link: LinkItem): Measure? {
    val sale = PriceDisplay.shown(link.price, link.originalPrice)?.sale ?: return null
    val amount = PriceText.amountOf(sale)?.takeIf { it > 0.0 } ?: return null
    return Measure(amount, amount, PriceText.currencyOf(sale))
}

/** Newest on ties. Price sorts keep products without a price at the end, newest first. */
internal fun sortProducts(products: List<LinkItem>, sort: LinkSort): List<LinkItem> {
    val name: (LinkItem) -> String = { it.title.ifBlank { it.domain }.trim() }
    return when (sort) {
        LinkSort.OLDEST -> products.sortedBy { it.createdAt }
        LinkSort.TITLE -> products.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, name).thenByDescending { it.createdAt })
        LinkSort.PRICE_LOW, LinkSort.PRICE_HIGH -> {
            val (priced, unpriced) = products.partition { measureOf(it) != null }
            // shortcut: sorts by the number only, so mixed currencies interleave; the slider and its currency switch narrow it
            val by = compareBy<LinkItem> { measureOf(it)!!.min }
            priced.sortedWith((if (sort == LinkSort.PRICE_LOW) by else by.reversed()).thenByDescending { it.createdAt }) +
                unpriced.sortedByDescending { it.createdAt }
        }
        else -> products.sortedByDescending { it.createdAt }
    }
}
