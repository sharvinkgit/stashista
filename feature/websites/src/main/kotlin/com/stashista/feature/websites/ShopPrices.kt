package com.stashista.feature.websites

import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.SitePriceRange
import com.stashista.core.model.StepRange
import com.stashista.core.model.StepScale

/** Pure rules of the shop price ranges (PARITY F16, F17). */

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

/** The handles for saved values: an end handle stays at the end, others go to the nearest stop. */
internal fun rangeOf(stops: List<Double>, low: Double?, high: Double?): StepRange {
    if (low == null) return StepRange(stops)
    val last = stops.lastIndex
    var l = StepScale.nearestIndex(stops, low)
    var h = if (high == null) last else StepScale.nearestIndex(stops, high)
    if (l >= h) { if (h == last) l = h - 1 else h = l + 1 }
    return StepRange(stops, l, h)
}
