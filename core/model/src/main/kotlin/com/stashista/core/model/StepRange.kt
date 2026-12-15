package com.stashista.core.model

/** A known price, follower count, or a shop's price range ([min] to [max]). [currency] is null for followers. */
data class Measure(val min: Double, val max: Double = min, val currency: String? = null)

/**
 * Two handles on a list of stops (PLAN section 6). [low] and [high] are stop indexes;
 * the handles stay at least one stop apart.
 */
data class StepRange(val stops: List<Double>, val low: Int = 0, val high: Int = stops.lastIndex) {
    init {
        require(stops.size >= 2 && low in stops.indices && high in stops.indices && low < high)
    }

    val isFull: Boolean get() = low == 0 && high == stops.lastIndex

    fun withLow(index: Int) = copy(low = index.coerceIn(0, high - 1))
    fun withHigh(index: Int) = copy(high = index.coerceIn(low + 1, stops.lastIndex))
    fun reset() = StepRange(stops)

    /** True when [min]..[max] overlaps the handles. At the end the high handle sets no upper limit. */
    fun keeps(min: Double, max: Double = min): Boolean =
        max >= stops[low] && (high == stops.lastIndex || min <= stops[high])

    /**
     * Same handle values on new stops (links changed): a handle at the end stays at the end, others go to the
     * nearest stop. Values are remembered, not positions.
     */
    fun withStops(newStops: List<Double>): StepRange {
        val last = newStops.lastIndex
        var l = StepScale.nearestIndex(newStops, stops[low])
        var h = if (high == stops.lastIndex) last else StepScale.nearestIndex(newStops, stops[high])
        when {
            l < h -> Unit
            h == last -> l = h - 1
            else -> h = l + 1
        }
        return StepRange(newStops, l, h)
    }

    data class Filtered<T>(val items: List<T>, val hiddenOtherCurrency: Int)

    companion object {
        /** Full range from 0 to [max], or null: with no known value above zero there is no slider. */
        fun of(max: Double): StepRange? = StepScale.steps(max).takeIf { it.size >= 2 }?.let { StepRange(it) }

        /**
         * Keeps [items] (already in the chosen sort order) that the slider lets through. Order: known values in
         * [currency], then other currencies (only at full range; otherwise hidden and counted), then unknown values
         * (only while the low handle is at zero). A null [range] keeps everything in the same order.
         */
        fun <T> filter(items: List<T>, range: StepRange?, currency: String?, measureOf: (T) -> Measure?): Filtered<T> {
            val known = ArrayList<T>()
            val other = ArrayList<T>()
            val unknown = ArrayList<T>()
            for (item in items) {
                val m = measureOf(item)?.takeUnless { it.min.isNaN() || it.max.isNaN() }
                when {
                    m == null -> if (range == null || range.low == 0) unknown += item
                    m.currency != currency -> other += item
                    range == null || range.keeps(m.min, m.max) -> known += item
                }
            }
            val full = range == null || range.isFull
            return Filtered(known + (if (full) other else emptyList()) + unknown, if (full) 0 else other.size)
        }

        /** Currencies by how often they are used, most common first (the default); a tie keeps the first seen. */
        fun currencies(values: List<String?>): List<String> =
            values.filterNotNull().groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    }
}
