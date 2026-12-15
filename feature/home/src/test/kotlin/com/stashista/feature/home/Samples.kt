package com.stashista.feature.home

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem

internal fun link(
    id: Long,
    title: String = "Link $id",
    domain: String = "example.com",
    category: LinkCategory = LinkCategory.WEBSITE,
    folderPath: String = "Websites",
    socialApp: String? = null,
    createdAt: Long = id,
    price: String? = null,
) = LinkItem(
    id = id, url = "https://$domain/p/$id", canonicalKey = "k$id", title = title, domain = domain, category = category,
    folderPath = folderPath, socialApp = socialApp, price = price, createdAt = createdAt, updatedAt = createdAt,
)

internal val sampleLinks = listOf(
    link(1, "Idli that stays soft until evening", "instagram.com", LinkCategory.SOCIAL, "Social/Instagram", "Instagram"),
    link(2, "Reel: 5 minute rasam", "instagram.com", LinkCategory.SOCIAL, "Social/Instagram", "Instagram"),
    link(3, "Steel pressure cooker 5 litre", "amazon.in", LinkCategory.PRODUCT, "Shopping/Kitchen", price = "₹1,299"),
    link(4, "How to season a cast iron pan", "seriouseats.com", LinkCategory.WEBSITE, "Cooking"),
    link(5, "Sambar powder from scratch", "example.com", LinkCategory.WEBSITE, "Cooking/South Indian"),
    link(6, "Weekend trip ideas", "lonelyplanet.com", LinkCategory.WEBSITE, "Travel"),
)
