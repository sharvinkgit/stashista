package com.stashista.core.model

/**
 * Two handles on a list of stops (PLAN section 6). [low] and [high] are stop indexes;
 * the handles stay at least one stop apart.
 */
data class StepRange(val stops: List<Double>, val low: Int = 0, val high: Int = stops.lastIndex) {
    init {
        require(stops.size >= 2 && low in stops.indices && high in stops.indices && low < high)
    }
}
