package com.stashista.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Pins v1.2 `StepScale` (reference ui/components/StepScale.kt) up to 1M; above 1M the Q1 steps apply (PLAN section 6). */
class StepScaleTest {

    @Test
    fun stepsBelowOneMillionAreTheV12Steps() {
        assertEquals(10.0, StepScale.stepAt(0.0))
        assertEquals(10.0, StepScale.stepAt(99.9))
        assertEquals(100.0, StepScale.stepAt(100.0))
        assertEquals(100.0, StepScale.stepAt(999.0))
        assertEquals(1_000.0, StepScale.stepAt(1_000.0))
        assertEquals(1_000.0, StepScale.stepAt(9_999.0))
        assertEquals(10_000.0, StepScale.stepAt(10_000.0))
        assertEquals(10_000.0, StepScale.stepAt(99_999.0))
        assertEquals(50_000.0, StepScale.stepAt(100_000.0))
        assertEquals(50_000.0, StepScale.stepAt(999_999.0))
    }

    @Test
    fun largerStepsAboveOneMillion_q1() {
        // change: Q1 (v1.2 kept 50,000 for everything from 100,000)
        assertEquals(500_000.0, StepScale.stepAt(1_000_000.0))
        assertEquals(500_000.0, StepScale.stepAt(9_999_999.0))
        assertEquals(5_000_000.0, StepScale.stepAt(10_000_000.0))
        assertEquals(5_000_000.0, StepScale.stepAt(99_999_999.0))
        assertEquals(50_000_000.0, StepScale.stepAt(100_000_000.0))
        assertEquals(50_000_000.0, StepScale.stepAt(5e9))
    }

    @Test
    fun stepsOfSmallMaxima() {
        assertEquals(listOf(0.0), StepScale.steps(0.0))
        assertEquals(listOf(0.0), StepScale.steps(-5.0))
        assertEquals(listOf(0.0), StepScale.steps(Double.NaN))
        assertEquals(listOf(0.0), StepScale.steps(Double.POSITIVE_INFINITY))
        assertEquals(listOf(0.0, 5.0), StepScale.steps(5.0))
        assertEquals(listOf(0.0, 10.0), StepScale.steps(10.0))
        assertEquals(listOf(0.0, 10.0, 20.0, 25.0), StepScale.steps(25.0))
        assertEquals((0..10).map { it * 10.0 }, StepScale.steps(100.0))
        assertEquals((0..9).map { it * 10.0 } + listOf(100.0, 150.0), StepScale.steps(150.0))
    }

    @Test
    fun stepsOfTypicalPriceMaxima() {
        val steps = StepScale.steps(64_990.0)
        assertEquals(35, steps.size)
        assertEquals(60_000.0, steps[steps.size - 2])
        assertEquals(64_990.0, steps.last())
        assertEquals(39, StepScale.steps(150_000.0).size) // PLAN section 6: 150,000 gives 39 stops
        assertEquals(56, StepScale.steps(1_000_000.0).size)
        assertEquals(listOf(950_000.0, 1_000_000.0), StepScale.steps(1_000_000.0).takeLast(2))
    }

    @Test
    fun stepsAboveOneMillion_q1() {
        // change: Q1
        val hundredMillion = StepScale.steps(100_000_000.0)
        assertEquals(92, hundredMillion.size) // v1.2 gave about 2,036
        listOf(1_000_000.0, 1_500_000.0, 10_000_000.0, 15_000_000.0, 100_000_000.0).forEach { assertTrue(it in hundredMillion, "$it") }
        assertEquals(103, StepScale.steps(650_000_000.0).size)
        val huge = StepScale.steps(1e12)
        assertEquals(StepScale.MAX_STEPS, huge.size)
        assertEquals(1e12, huge.last())
        assertEquals(listOf(0.0, 10.0, 20.0, 30.0), StepScale.steps(1_000_001.0).take(4))
        assertEquals(listOf(1_000_000.0, 1_000_001.0), StepScale.steps(1_000_001.0).takeLast(2))
    }

    @Test
    fun stopsAlwaysStartAtZeroEndAtMaxAndAscend() {
        listOf(1.0, 7.0, 99.0, 100.0, 101.0, 999.0, 1_234.0, 64_990.0, 100_000.0, 123_456.0, 999_999.0, 1_000_000.0, 1_234_567.0,
            9_999_999.0, 12_345_678.0, 123_456_789.0, 650_000_000.0, 1e10).forEach { max ->
            val s = StepScale.steps(max)
            assertEquals(0.0, s.first(), "$max")
            assertEquals(max, s.last(), "$max")
            assertTrue(s.zipWithNext().all { (a, b) -> a < b }, "ascending for $max")
            assertTrue(s.size <= StepScale.MAX_STEPS, "$max")
        }
    }

    @Test
    fun snapAndNearestIndex() {
        assertEquals(30.0, StepScale.snap(35.0, 100.0)) // ties go to the lower stop
        assertEquals(40.0, StepScale.snap(36.0, 100.0))
        assertEquals(90.0, StepScale.snap(95.0, 100.0))
        assertEquals(0.0, StepScale.snap(-5.0, 100.0))
        assertEquals(0.0, StepScale.snap(Double.NaN, 100.0))
        assertEquals(100.0, StepScale.snap(1_000.0, 100.0))
        assertEquals(5.0, StepScale.snap(7.0, 5.0))
        assertEquals(0.0, StepScale.snap(2.0, 5.0))
        assertEquals(5.0, StepScale.snap(3.0, 5.0))
        assertEquals(0, StepScale.nearestIndex(listOf(0.0), 50.0))
        assertEquals(2, StepScale.nearestIndex(listOf(0.0, 10.0, 20.0), 20.0))
        assertEquals(1, StepScale.nearestIndex(listOf(0.0, 10.0, 20.0), 11.0))
    }

    @Test
    fun middle() {
        assertEquals(50.0, StepScale.middle(100.0))
        assertEquals(0.0, StepScale.middle(0.0))
        assertEquals(5.0, StepScale.middle(5.0))
        assertEquals(800.0, StepScale.middle(64_990.0))
    }

    @Test
    fun compact() {
        fun c(expected: String, v: Double) = assertEquals(expected, StepScale.compact(v), "compact($v)")
        c("950", 950.0)
        c("0", 0.0)
        c("0", 0.4)
        c("13", 12.5)
        c("100", 99.99)
        c("1K", 999.6)
        c("1K", 1_000.0)
        c("1.2K", 1_200.0)
        c("1.2K", 1_250.0) // truncated, never rounded up
        c("1.9K", 1_999.0)
        c("1K", 1_050.0)
        c("1.1K", 1_100.0)
        c("15K", 15_000.0)
        c("100K", 100_000.0)
        c("999K", 999_999.0)
        c("1M", 1_000_000.0)
        c("2.5M", 2_500_000.0)
        c("3B", 3_000_000_000.0)
        c("1000B", 1e12)
        c("0", -5.0)
        c("0", Double.NaN)
    }
}
