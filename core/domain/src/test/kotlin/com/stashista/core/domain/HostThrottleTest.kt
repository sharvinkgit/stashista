package com.stashista.core.domain

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PARITY G16: one request per host at a time, 1 s apart, and a pause after 429 or 403. */
class HostThrottleTest {

    private fun TestScope.throttle() = HostThrottle(now = { currentTime })

    @Test
    fun theSameHostWaitsOneSecondAfterTheLastRequestEnded() = runTest {
        val throttle = throttle()
        val starts = mutableListOf<Long>()
        val jobs = List(3) {
            async { throttle.run("shop.example") { starts += currentTime; delay(200); it } }
        }
        assertEquals(listOf(0, 1, 2), jobs.map { it.await() })
        assertEquals(listOf(0L, 1_200L, 2_400L), starts)
    }

    @Test
    fun differentHostsDoNotWaitForEachOther() = runTest {
        val throttle = throttle()
        val starts = mutableMapOf<String, Long>()
        listOf("a.example", "b.example", "c.example").map { host ->
            async { throttle.run(host) { starts[host] = currentTime } }
        }.forEach { it.await() }
        assertEquals(setOf(0L), starts.values.toSet())
    }

    @Test
    fun hostNamesIgnoreCase() = runTest {
        val throttle = throttle()
        throttle.run("Shop.Example") {}
        val start = currentTime
        throttle.run("shop.example") {}
        assertEquals(1_000L, currentTime - start)
    }

    @Test
    fun aBlockedHostIsSkippedUntilThePauseEnds() = runTest {
        val throttle = throttle()
        throttle.block("shop.example", forMillis = 60_000)
        assertTrue(throttle.isBlocked("shop.example"))
        var ran = false
        assertNull(throttle.run("shop.example") { ran = true })
        assertFalse(ran)
        assertFalse(throttle.isBlocked("other.example"))

        advanceTimeBy(60_001)
        assertFalse(throttle.isBlocked("shop.example"))
        assertEquals(7, throttle.run("shop.example") { 7 })
    }

    @Test
    fun aShorterBlockNeverShortensALongerOne() = runTest {
        val throttle = throttle()
        throttle.block("shop.example", forMillis = 60_000)
        throttle.block("shop.example", forMillis = 1_000)
        advanceTimeBy(30_000)
        assertTrue(throttle.isBlocked("shop.example"))
    }

    @Test
    fun aBlockThatArrivesWhileWaitingStopsTheWaitingRequest() = runTest {
        val throttle = throttle()
        throttle.run("shop.example") {}
        var ran = false
        val waiting = async { throttle.run("shop.example") { ran = true } }
        runCurrent()
        throttle.block("shop.example", forMillis = 60_000) // the request before answered 429
        assertNull(waiting.await())
        assertFalse(ran)
    }

    @Test
    fun aFailingRequestStillFreesTheHostAndKeepsTheGap() = runTest {
        val throttle = throttle()
        assertFailsWith<IllegalStateException> { throttle.run("shop.example") { error("site broke") } }
        val start = currentTime
        assertEquals(1, throttle.run("shop.example") { 1 })
        assertEquals(1_000L, currentTime - start)
    }

    @Test
    fun cancellingAWaitingRequestFreesTheQueue() = runTest {
        val throttle = throttle()
        throttle.run("shop.example") {}
        val cancelled = launch { throttle.run("shop.example") { error("must not run") } }
        runCurrent()
        cancelled.cancel(CancellationException("screen closed"))
        assertEquals(2, throttle.run("shop.example") { 2 })
    }
}
