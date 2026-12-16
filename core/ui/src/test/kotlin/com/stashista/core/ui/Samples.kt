package com.stashista.core.ui

import com.stashista.core.model.CategoryMenu
import com.stashista.core.model.CategoryOption
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem

fun sampleLink(
    id: Long = 1,
    title: String = "Idli that stays soft until evening",
    url: String = "https://www.instagram.com/p/abc123/",
    domain: String = "instagram.com",
    category: LinkCategory = LinkCategory.SOCIAL,
    folderPath: String = "Social/Instagram",
    price: String? = null,
    originalPrice: String? = null,
    approx: Boolean = false,
    soldOut: Boolean = false,
    inCart: Boolean = false,
    isOrder: Boolean = false,
) = LinkItem(
    id = id, url = url, canonicalKey = "k$id", title = title, domain = domain, category = category,
    folderPath = folderPath, price = price, originalPrice = originalPrice, priceApprox = approx,
    soldOut = soldOut, inCart = inCart, isOrder = isOrder, createdAt = 0, updatedAt = 0,
)

fun sampleMenu() = CategoryMenu(
    listOf(
        CategoryOption("all", "All links", 31),
        CategoryOption("social:instagram", "Instagram", 12, "Social/Instagram"),
        CategoryOption("social:youtube", "YouTube", 4, "Social/YouTube"),
        CategoryOption("social:x", "X", 0, "Social/X"),
        CategoryOption("f:cooking", "Cooking", 9, "Cooking"),
        CategoryOption("f:cooking/south", "South Indian", 5, "Cooking/South Indian", indent = 1),
    ),
    selectedKey = "social:instagram",
)
