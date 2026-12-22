package com.stashista.feature.websites

import com.stashista.core.model.RangeSource
import com.stashista.core.model.SitePriceRange

internal fun shop(domain: String, min: Double, max: Double, currency: String? = "₹", approximate: Boolean = false) =
    SitePriceRange(domain, min, max, currency, RangeSource.SHOPIFY, approximate, updatedAt = 0)
