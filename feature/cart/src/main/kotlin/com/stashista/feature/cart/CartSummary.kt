package com.stashista.feature.cart

import com.stashista.core.model.CartState
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.PriceText
import com.stashista.core.model.SiteNames

/**
 * Best-effort total (PARITY H02, v1.2 `CartSummary`): the sale prices are added only when every priced item
 * uses one currency. Items without a readable price are counted in `items` but not in `pricedCount`.
 */
internal fun cartState(items: List<LinkItem>): CartState {
    val priced = items.mapNotNull { link ->
        val sale = PriceDisplay.shown(link.price, link.originalPrice)?.sale ?: return@mapNotNull null
        PriceText.amountOf(sale)?.takeIf { it > 0.0 }?.let { it to PriceText.currencyOf(sale) }
    }
    val currencies = priced.map { it.second }.toSet()
    val mixed = currencies.size > 1
    val total = if (priced.isNotEmpty() && !mixed) PriceDisplay.price(priced.sumOf { it.first }, currencies.first()) else null
    return CartState(Load.Ready(items), pricedCount = priced.size, total = total, mixedCurrencies = mixed)
}

/** One shop in the cart and the product pages in it, for the hand-off in checkout (PARITY H04). */
internal data class Shop(val name: String, val urls: List<String>)

internal fun shopsOf(items: List<LinkItem>): List<Shop> =
    items.groupBy { SiteNames.nameOf(it.domain) }.map { (name, list) -> Shop(name, list.map { it.url }) }
