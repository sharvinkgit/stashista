package com.stashista.core.data

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DatabaseObserveTest {
    private fun insertHistory(url: String) = { db: android.database.sqlite.SQLiteDatabase ->
        db.execSQL("INSERT INTO history(url,visited_at) VALUES(?,1)", arrayOf(url))
    }

    @Test
    fun emitsAtOnceThenAfterCommitOfWatchedTable() = runTest {
        val db = newDb()
        try {
            db.observe("history") { it.count("history") }.test {
                assertEquals(0L, awaitItem())
                db.write("history", block = insertHistory("https://a.example"))
                assertEquals(1L, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun notNotifiedAfterRollback() = runTest {
        val db = newDb()
        try {
            db.observe("history") { it.count("history") }.test {
                assertEquals(0L, awaitItem())
                assertFailsWith<IllegalStateException> {
                    db.write("history") { d -> insertHistory("https://a.example")(d); error("boom") }
                }
                expectNoEvents()
                assertEquals(null, db.changes.value["history"])
                cancelAndIgnoreRemainingEvents()
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun onlyTheNamedTablesAreAnnounced() = runTest {
        val db = newDb()
        try {
            db.observe("links") { it.count("links") }.test {
                assertEquals(0L, awaitItem())
                db.write("history", block = insertHistory("https://a.example"))
                expectNoEvents()
                assertEquals(1L, db.changes.value["history"])
                assertTrue("links" !in db.changes.value)
                cancelAndIgnoreRemainingEvents()
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun announcedOnlyAfterCommitIsVisibleToReaders() = runTest {
        val db = newDb()
        try {
            var seenInsideWrite = -1
            db.changes.let { }
            db.write("history") { d ->
                insertHistory("https://a.example")(d)
                seenInsideWrite = (db.changes.value["history"] ?: 0L).toInt()
            }
            assertEquals(0, seenInsideWrite)
            assertEquals(1L, db.changes.value["history"])
        } finally {
            db.close()
        }
    }
}
