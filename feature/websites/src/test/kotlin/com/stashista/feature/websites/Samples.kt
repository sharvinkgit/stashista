package com.stashista.feature.websites

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.RangeSource
import com.stashista.core.model.SitePriceRange

internal fun site(
    id: Long,
    title: String,
    domain: String,
    category: LinkCategory = LinkCategory.WEBSITE,
    folder: String = "Websites/$domain",
    description: String = "",
) = LinkItem(
    id = id, url = "https://$domain/p$id", canonicalKey = "k$id", title = title, description = description, domain = domain,
    category = category, folderPath = folder, createdAt = id * 1000, updatedAt = id * 1000,
)

internal fun social(id: Long, title: String) = site(id, title, "instagram.com", LinkCategory.SOCIAL, "Social/Instagram")

internal fun shop(domain: String, min: Double, max: Double, currency: String? = "₹", approximate: Boolean = false) =
    SitePriceRange(domain, min, max, currency, RangeSource.SHOPIFY, approximate, updatedAt = 0)
