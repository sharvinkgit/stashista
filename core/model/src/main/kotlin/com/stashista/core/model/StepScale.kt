package com.stashista.core.model

import kotlin.math.abs

/**
 * Pure (Android-free) stepped scale used by the two-way slider (`StepRange`) for prices and follower counts.
 *
 * Steps grow with the magnitude of the value: every 10 below 100, every 100 below 1,000,
 * every 1,000 below 10,000, every 10,000 below 100,000 and every 50,000 up to 1M. Above 1M the
 * steps are larger (Q1, PLAN section 6): 500K up to 10M, 5M up to 100M, then 50M. The scale always
 * starts at 0 and always ends exactly at `max` (so the right end shows everything).
 *
 * The slider moves over step INDICES (each step is equally wide on screen), which keeps small
 * values precise while still reaching very large maxima; the "middle" default is the middle
 * index.
 */
object StepScale {

    /** Upper bound on generated steps, protects against absurd maxima (e.g. 10^12 followers). */
    const val MAX_STEPS: Int = 5_000

    /** Step size that applies starting at [value]. */
    fun stepAt(value: Double): Double = when {
        value < 100.0 -> 10.0
        value < 1_000.0 -> 100.0
        value < 10_000.0 -> 1_000.0
        value < 100_000.0 -> 10_000.0
        value < 1_000_000.0 -> 50_000.0
        // change: Q1 (v1.2 kept 50,000 for every value from 100,000, which gave 2,036 stops for 100M followers)
        value < 10_000_000.0 -> 500_000.0
        value < 100_000_000.0 -> 5_000_000.0
        else -> 50_000_000.0
    }

    /** Ascending stops from 0 to [max] (inclusive). A non-positive / invalid max gives [0.0]. */
    fun steps(max: Double): List<Double> {
        val top = sanitize(max)
        if (top <= 0.0) return listOf(0.0)
        val result = ArrayList<Double>()
        var x = 0.0
        while (x < top && result.size < MAX_STEPS - 1) {
            result += x
            x += stepAt(x)
        }
        result += top
        return result
    }

    /** Value of the stop nearest to [v] (ties go to the lower stop). */
    fun snap(v: Double, max: Double): Double {
        val stops = steps(max)
        return stops[nearestIndex(stops, v)]
    }

    /** Index of the stop nearest to [v] in [stops] (sorted ascending, non-empty). */
    fun nearestIndex(stops: List<Double>, v: Double): Int {
        if (stops.size <= 1 || v.isNaN() || v <= stops.first()) return 0
        if (v >= stops.last()) return stops.lastIndex
        var lo = 0
        var hi = stops.lastIndex
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (stops[mid] <= v) lo = mid else hi = mid
        }
        return if (abs(v - stops[lo]) <= abs(stops[hi] - v)) lo else hi
    }

    /** Default thumb position: the stop in the middle of the scale. */
    fun middle(max: Double): Double {
        val stops = steps(max)
        return stops[stops.size / 2]
    }

    private fun sanitize(v: Double): Double = if (v.isNaN() || v.isInfinite() || v < 0.0) 0.0 else v
}
