package com.stashista.core.model

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PLAN section 6: the two-way slider for prices and followers. */
class StepRangeTest {

    private data class Item(val name: String, val measure: Measure?)

    private val stops = StepScale.steps(64_990.0)
    private fun at(value: Double) = stops.indexOf(value).also { require(it >= 0) { "$value is not a stop" } }
    private val full = StepRange(stops)
    private val moved = full.withLow(at(500.0)).withHigh(at(2_000.0))

    private fun names(result: StepRange.Filtered<Item>) = result.items.map { it.name }

    @Test
    fun noSliderWithoutAKnownValueAboveZero() {
        assertNull(StepRange.of(0.0))
        assertNull(StepRange.of(-3.0))
        assertNull(StepRange.of(Double.NaN))
        val range = StepRange.of(64_990.0)!!
        assertEquals(StepRange(stops), range)
        assertTrue(range.isFull)
        assertEquals(64_990.0, range.stops.last())
    }

    @Test
    fun handlesStayAtLeastOneStopApart() {
        assertEquals(stops.lastIndex - 1, full.withLow(stops.lastIndex).low)
        assertEquals(stops.lastIndex - 1, full.withLow(999).low)
        val lowered = full.withHigh(0)
        assertEquals(0 to 1, lowered.low to lowered.high)
        assertEquals(0, full.withLow(-5).low)
        assertFalse(moved.isFull)
        assertEquals(full, moved.reset())
        val random = Random(7)
        var r = full
        repeat(2_000) {
            r = if (random.nextBoolean()) r.withLow(random.nextInt(-3, stops.size + 3)) else r.withHigh(random.nextInt(-3, stops.size + 3))
            assertTrue(r.low < r.high && r.low >= 0 && r.high <= stops.lastIndex, "$r")
        }
    }

    @Test
    fun knownValuesBetweenTheHandles() {
        assertTrue(moved.keeps(500.0))
        assertTrue(moved.keeps(1_000.0))
        assertTrue(moved.keeps(2_000.0))
        assertFalse(moved.keeps(499.0))
        assertFalse(moved.keeps(2_001.0))
    }

    @Test
    fun noUpperLimitWhileTheHighHandleIsAtTheEnd() {
        val fromFiveHundred = full.withLow(at(500.0))
        assertTrue(fromFiveHundred.keeps(64_990.0))
        assertTrue(fromFiveHundred.keeps(99_999.0)) // saved after the stops were made
        assertFalse(fromFiveHundred.keeps(400.0))
    }

    @Test
    fun aShopRangeIsKeptWhenTheRangesOverlap() {
        assertTrue(moved.keeps(100.0, 900.0))
        assertTrue(moved.keeps(1_900.0, 30_000.0))
        assertTrue(moved.keeps(100.0, 30_000.0))
        assertFalse(moved.keeps(2_100.0, 3_000.0))
        assertFalse(moved.keeps(10.0, 400.0))
    }

    @Test
    fun unknownValuesComeLastAndOnlyWhileTheLowHandleIsAtZero() {
        val items = listOf(Item("u1", null), Item("a", Measure(700.0)), Item("u2", null), Item("b", Measure(64_990.0)))
        assertEquals(listOf("a", "b", "u1", "u2"), names(StepRange.filter(items, full, null) { it.measure }))
        val onlyHighMoved = full.withHigh(at(2_000.0))
        assertEquals(listOf("a", "u1", "u2"), names(StepRange.filter(items, onlyHighMoved, null) { it.measure }))
        assertEquals(listOf("a"), names(StepRange.filter(items, moved, null) { it.measure }))
        assertEquals(listOf("a", "b", "u1", "u2"), names(StepRange.filter(items, null, null) { it.measure }))
        val broken = listOf(Item("nan", Measure(Double.NaN)), Item("a", Measure(700.0)))
        assertEquals(listOf("a", "nan"), names(StepRange.filter(broken, full, null) { it.measure }))
    }

    @Test
    fun otherCurrenciesAreListedAtFullRangeAndHiddenAndCountedOnceAHandleMoves() {
        val items = listOf(
            Item("usd", Measure(10.0, currency = "$")),
            Item("unknown", null),
            Item("inr1", Measure(1_000.0, currency = "₹")),
            Item("noCurrency", Measure(1_000.0, currency = null)),
            Item("inr2", Measure(64_990.0, currency = "₹")),
        )
        val atFull = StepRange.filter(items, full, "₹") { it.measure }
        assertEquals(listOf("inr1", "inr2", "usd", "noCurrency", "unknown"), names(atFull))
        assertEquals(0, atFull.hiddenOtherCurrency)

        val highMoved = StepRange.filter(items, full.withHigh(at(2_000.0)), "₹") { it.measure }
        assertEquals(listOf("inr1", "unknown"), names(highMoved))
        assertEquals(2, highMoved.hiddenOtherCurrency)

        val lowMoved = StepRange.filter(items, full.withLow(at(500.0)), "₹") { it.measure }
        assertEquals(listOf("inr1", "inr2"), names(lowMoved))
        assertEquals(2, lowMoved.hiddenOtherCurrency)
    }

    @Test
    fun theMostCommonCurrencyComesFirst() {
        assertEquals(listOf("₹", "$", "€"), StepRange.currencies(listOf("₹", "$", "₹", null, "€", "$", "₹")))
        assertEquals(listOf("€", "$"), StepRange.currencies(listOf("€", "$"))) // a tie keeps the first seen
        assertEquals(emptyList(), StepRange.currencies(listOf(null, null)))
    }

    @Test
    fun valuesNotPositionsAreRememberedWhenTheStopsChange() {
        val bigger = StepScale.steps(150_000.0)
        val rebased = moved.withStops(bigger)
        assertEquals(500.0, rebased.stops[rebased.low])
        assertEquals(2_000.0, rebased.stops[rebased.high])

        val toEnd = full.withLow(at(500.0)).withStops(bigger)
        assertEquals(bigger.lastIndex, toEnd.high) // the end stays at the end
        assertEquals(500.0, toEnd.stops[toEnd.low])

        val smaller = full.withLow(at(800.0)).withHigh(at(2_000.0)).withStops(StepScale.steps(1_250.0))
        assertEquals(800.0, smaller.stops[smaller.low])
        assertEquals(1_250.0, smaller.stops[smaller.high]) // nearest stop to 2,000

        val squeezed = full.withLow(at(20.0)).withHigh(at(30.0)).withStops(listOf(0.0, 25.0))
        assertEquals(0 to 1, squeezed.low to squeezed.high)
        val squeezedHigh = full.withLow(at(40_000.0)).withHigh(at(50_000.0)).withStops(listOf(0.0, 10.0, 20.0))
        assertEquals(1 to 2, squeezedHigh.low to squeezedHigh.high)
    }
}
