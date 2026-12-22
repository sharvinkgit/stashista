package com.stashista.core.data

import app.cash.turbine.test
import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.Failure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PendingRepositoryTest {

    @Test
    fun theSameAddressKeepsOneRowAndTakesANewTitle() = envTest { e ->
        val first = e.pending.add("https://a.example/1", null, null)
        val again = e.pending.add(" https://a.example/1 ", "Title", "Reading")
        assertEquals(first, again)
        assertEquals(1L, e.count("pending"))
        e.pending.observeAll().test {
            val row = awaitItem().single()
            assertEquals("Title", row.title)
            assertEquals("Reading", row.folderPath)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aBlankAddressIsNotQueued() = envTest { e ->
        assertEquals(-1L, e.pending.add("  ", null, null))
        assertEquals(0L, e.count("pending"))
    }

    @Test
    fun nextIsTheOldestRowAndSkipsTheOnesInWork() = envTest { e ->
        val a = e.pending.add("https://a.example/1", null, null)
        val b = e.pending.add("https://a.example/2", null, null)
        val c = e.pending.add("https://a.example/3", null, null)
        assertEquals(a, e.pending.next(emptySet())!!.id)
        assertEquals(b, e.pending.next(setOf(a))!!.id)
        assertEquals(c, e.pending.next(setOf(a, b))!!.id)
        assertNull(e.pending.next(setOf(a, b, c)))
    }

    @Test
    fun aFailedRowStaysWithItsErrorAndCountsAttempts() = envTest { e ->
        val id = e.pending.add("https://a.example/1", null, null)
        e.pending.markFailed(id, Failure.OFFLINE)
        e.pending.markFailed(id, Failure.TIMEOUT)
        val row = e.pending.next(emptySet())!!
        assertEquals(2, row.attempts)
        assertEquals(Failure.TIMEOUT, row.lastError)
    }

    @Test
    fun removeAndCountFollowTheQueue() = envTest { e ->
        e.pending.observeCount().test {
            assertEquals(0, awaitItem())
            val id = e.pending.add("https://a.example/1", null, null)
            assertEquals(1, awaitItem())
            e.pending.remove(id)
            assertEquals(0, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun idsAreNeverReused() = envTest { e ->
        val first = e.pending.add("https://a.example/1", null, null)
        e.pending.remove(first)
        assertTrue(e.pending.add("https://a.example/2", null, null) > first)
    }

    @Test
    fun aWaitingKeyIsFoundUntilItsLastRowIsGone() = envTest { e ->
        val key = CanonicalKeys.keyOf("https://a.example/1")
        assertFalse(e.pending.hasKey(key))
        val first = e.pending.add("https://a.example/1", null, null) // added after the first look
        val twin = e.pending.add("https://www.a.example/1?utm_source=x", null, null) // another address, same key
        assertTrue(e.pending.hasKey(key))
        e.pending.remove(first)
        assertTrue(e.pending.hasKey(key))
        e.pending.remove(twin)
        assertFalse(e.pending.hasKey(key))
    }

    @Test
    fun aRowWrittenByAnotherHandIsFound() = envTest { e ->
        assertFalse(e.pending.hasKey(CanonicalKeys.keyOf("https://a.example/1")))
        // As a restore does: straight into the table.
        e.db.write("pending") { it.execSQL("INSERT INTO pending(url, added_at) VALUES('https://a.example/1', 1)") }
        assertTrue(e.pending.hasKey(CanonicalKeys.keyOf("https://a.example/1")))
    }

    @Test
    fun aLongListOfRowsToSkipIsAccepted() = envTest { e ->
        val id = e.pending.add("https://a.example/1", null, null)
        assertEquals("https://a.example/1", e.pending.get(id)!!.url)
        assertEquals(id, e.pending.next((10_000L..12_000L).toSet())!!.id)
        assertNull(e.pending.next((10_000L..12_000L).toSet() + id))
        e.pending.remove(id)
        assertNull(e.pending.get(id))
    }
}
