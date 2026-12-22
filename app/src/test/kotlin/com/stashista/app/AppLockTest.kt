package com.stashista.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The timing rule. The clock counts from the start of the phone, so the date and time play no part. */
class AppLockTest {
    private var now = 5_000L
    private var turnedOff = 0
    private val lock = AppLock({ now }) { turnedOff++ }

    private fun away(ms: Long) {
        lock.left()
        now += ms
        lock.returned()
    }

    @Test fun startsLockedAndLocksAgainAfterAMinuteAway() {
        assertFalse(lock.open)
        away(0)
        assertFalse(lock.open)
        lock.passed()
        away(AppLock.STAYS_OPEN_MS - 1)
        assertTrue(lock.open)
        away(AppLock.STAYS_OPEN_MS - 1) // each time away counts for itself
        assertTrue(lock.open)
        now += 10 * AppLock.STAYS_OPEN_MS // in use the whole time
        lock.returned()
        assertTrue(lock.open)
        away(AppLock.STAYS_OPEN_MS)
        assertFalse(lock.open)
        lock.returned()
        assertFalse(lock.open)
    }

    @Test fun aPickedFileWaitsUntilThePageIsGoneAndNothingElseWaits() {
        val got = mutableListOf<String>()
        lock.deliver { got += "check" }
        lock.passed()
        away(1)
        lock.deliver { got += "quick" }
        away(AppLock.STAYS_OPEN_MS)
        lock.deliver { got += "slow" }
        assertEquals(listOf("check", "quick"), got)
        lock.shown()
        lock.shown()
        assertEquals(listOf("check", "quick", "slow"), got)
        away(AppLock.STAYS_OPEN_MS) // locked already: this can only be the check itself
        lock.deliver { got += "check" }
        assertEquals(4, got.size)
    }

    @Test fun aPhoneWithoutALockOpensAndSwitchesItOff() {
        lock.screenLockGone()
        assertTrue(lock.open)
        assertEquals(1, turnedOff)
    }
}
