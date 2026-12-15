package com.stashista.feature.products

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.ProductsState
import com.stashista.core.model.LinkSort
import com.stashista.core.model.Load
import com.stashista.core.model.RangeFilter
import com.stashista.core.model.StepRange

internal fun product(
    id: Long,
    title: String,
    price: String?,
    folder: String = "Shopping/Products/Kitchen",
    original: String? = null,
    soldOut: Boolean = false,
    inCart: Boolean = false,
) = LinkItem(
    id = id, url = "https://shop.example/p/$id", canonicalKey = "k$id", title = title, domain = "shop.example",
    category = LinkCategory.PRODUCT, folderPath = folder, price = price, originalPrice = original, soldOut = soldOut,
    inCart = inCart, createdAt = id, updatedAt = id,
)

internal val sampleProducts = listOf(
    product(1, "Steel pressure cooker 5 litre", "₹1,299", original = "₹1,999"),
    product(2, "Cast iron pan", "₹2,450", inCart = true),
    product(3, "Noise cancelling headphones", "₹64,990", "Shopping/Products/Tech"),
    product(4, "Linen shirt", "₹899", "Shopping/Products/Clothes", soldOut = true),
    product(5, "Travel mug", "$20", "Shopping/Products/Kitchen"),
    product(6, "Desk lamp", null, "Shopping/Products/Tech"),
)

/** What the ViewModel would hold for [sampleProducts] at full range, newest first. */
internal fun sampleView(range: StepRange? = null): ProductsView {
    val scale = StepRange.of(64_990.0)!!.let { range ?: it }
    val list = sortProducts(sampleProducts, LinkSort.NEWEST)
    return ProductsView(
        ProductsState(
            products = Load.Ready(list), totalProducts = sampleProducts.size, menu = productsMenu(sampleProducts, KEY_ALL),
            price = RangeFilter(scale, "₹", listOf("₹", "$")), cartCount = 1,
        ),
    )
}
