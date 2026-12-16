package com.stashista.feature.cart

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem

internal fun product(
    id: Long,
    title: String,
    price: String?,
    domain: String = "shop.example",
    original: String? = null,
    soldOut: Boolean = false,
    inCart: Boolean = true,
    orderedAt: Long? = null,
) = LinkItem(
    id = id, url = "https://$domain/p/$id", canonicalKey = "k$id", title = title, domain = domain,
    category = LinkCategory.PRODUCT, folderPath = "Shopping/Products", price = price, originalPrice = original,
    soldOut = soldOut, inCart = inCart && orderedAt == null, isOrder = orderedAt != null, orderedAt = orderedAt,
    createdAt = id, updatedAt = id,
)

internal val sampleCart = listOf(
    product(1, "Steel pressure cooker", "₹1,299", original = "₹1,999"),
    product(2, "Cast iron pan", "₹2,450", domain = "other.example"),
    product(3, "Linen shirt", "₹899", soldOut = true),
    product(4, "Desk lamp", null, domain = "other.example"),
)

internal val sampleOrders = listOf(
    product(11, "Travel mug", "$20", orderedAt = 1_700_000_000_000),
    product(12, "Wool scarf", "₹799", domain = "other.example", orderedAt = 1_690_000_000_000),
)
