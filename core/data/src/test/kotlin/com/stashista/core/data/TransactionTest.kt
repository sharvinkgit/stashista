package com.stashista.core.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class TransactionTest {
    @Test
    fun failedWriteRollsBackEverything() = runBlocking {
        val db = newDb()
        try {
            assertFailsWith<IllegalStateException> {
                db.write("history", "settings") { d ->
                    d.execSQL("INSERT INTO history(url,visited_at) VALUES('https://a.example',1)")
                    d.execSQL("INSERT INTO settings(name,value) VALUES('a','b')")
                    error("boom")
                }
            }
            assertEquals(0L, db.read { it.count("history") })
            assertEquals(0L, db.read { it.count("settings") })
            // The database still works afterwards.
            db.write("history") { it.execSQL("INSERT INTO history(url,visited_at) VALUES('https://b.example',1)") }
            assertEquals(1L, db.read { it.count("history") })
        } finally {
            db.close()
        }
    }

    @Test
    fun aConstraintFailureRollsBackTheEarlierStatements() = runBlocking {
        val db = newDb()
        try {
            assertFailsWith<android.database.sqlite.SQLiteException> {
                db.write("links") { d ->
                    d.execSQL("INSERT INTO settings(name,value) VALUES('a','b')")
                    // canonical_key must not be blank
                    d.execSQL("INSERT INTO links(url,canonical_key,category,folder_path,created_at,updated_at) VALUES('u','','WEBSITE','Websites',1,1)")
                }
            }
            assertEquals(0L, db.read { it.count("settings") })
        } finally {
            db.close()
        }
    }

    @Test
    fun foreignKeysAreEnforcedAndCascade() = runBlocking {
        val db = newDb()
        try {
            assertFailsWith<android.database.sqlite.SQLiteException> {
                db.write { it.execSQL("INSERT INTO link_tags(link_id,folder_path,source,created_at) VALUES(99,'x','USER',1)") }
            }
            db.write {
                it.execSQL("INSERT INTO links(url,canonical_key,category,folder_path,created_at,updated_at) VALUES('u','k','WEBSITE','Websites',1,1)")
                it.execSQL("INSERT INTO link_tags(link_id,folder_path,source,created_at) VALUES(1,'x','USER',1)")
                it.execSQL("DELETE FROM links")
            }
            assertEquals(0L, db.read { it.count("link_tags") })
        } finally {
            db.close()
        }
    }

    @Test
    fun onlyOneWriteRunsAtATime() = runBlocking {
        val db = newDb()
        try {
            val inside = AtomicInteger()
            val maxInside = AtomicInteger()
            (1..20).map { i ->
                async {
                    db.write("history") { d ->
                        maxInside.accumulateAndGet(inside.incrementAndGet(), ::maxOf)
                        d.execSQL("INSERT INTO history(url,visited_at) VALUES('https://a.example/$i',1)")
                        inside.decrementAndGet()
                    }
                }
            }.awaitAll()
            assertEquals(1, maxInside.get())
            assertEquals(20L, db.read { it.count("history") })
            assertTrue(Thread.currentThread().name != "stashista-db-writer")
        } finally {
            db.close()
        }
    }
}
