package com.stashista.core.data

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import com.stashista.core.model.LinkKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    @Test
    fun thereIsAStoredFileForEveryVersion() {
        val names = storedFiles().map { it.name }
        assertTrue("stored files: $names", names.size >= StashistaDatabase.VERSION)
        (1..StashistaDatabase.VERSION).forEach { assertTrue("v$it.db missing", "v$it.db" in names) }
    }

    @Test
    fun everyStoredFileOpensWithSameSchemaSameRowsAndASaveWorks() = runBlocking {
        val fresh = newDb()
        val freshSchema = try { schemaDump(fresh.writableDatabase) } finally { fresh.close() }

        for (stored in storedFiles()) {
            val copy = tempFile().also { stored.copyTo(it, overwrite = true) }
            val before = rows(copy)

            val db = newDb(copy)
            try {
                val sqlite = db.writableDatabase
                assertEquals("${stored.name}: version", StashistaDatabase.VERSION, sqlite.userVersion())
                assertEquals("${stored.name}: schema", freshSchema, schemaDump(sqlite))
                // Every row of the old file is still there, in the columns the old file had.
                before.forEach { (table, expected) ->
                    val columns = expected.columns.joinToString(",")
                    val after = sqlite.rawQuery("SELECT $columns FROM $table ORDER BY rowid", null).use { c ->
                        generateSequence { if (c.moveToNext()) (0 until c.columnCount).map { cell(c, it) } else null }.toList()
                    }
                    assertEquals("${stored.name}: $table", expected.rows, after)
                }
                // A normal save works.
                val links = db.read { it.count("links") }
                db.write("links") {
                    it.execSQL("INSERT INTO links(url,canonical_key,category,folder_path,created_at,updated_at) VALUES('https://new.example','new.example','WEBSITE','Websites',1,1)")
                }
                assertEquals(links + 1, db.read { it.count("links") })
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun linksOfVersion1AreReadWithTheNewDefaults() = runBlocking {
        val copy = tempFile().also { storedFiles().first().copyTo(it, overwrite = true) }
        val before = rows(copy).getValue("links").rows.size
        val db = newDb(copy)
        try {
            val links = db.read { LinkSql.query(it) }
            assertTrue(before > 0)
            assertEquals(before, links.size)
            links.forEach { l ->
                assertEquals(l.copy(kind = LinkKind.LINK, detail = "", favourite = false, seenAt = null, durationSec = null, brand = null, creatorName = null), l)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun aStepThatFailsHalfwayLeavesVersion1AsItWas() {
        val copy = tempFile().also { storedFiles().first().copyTo(it, overwrite = true) }
        // The last table of the step is already there, so the step fails after it has added every column.
        SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.execSQL("CREATE TABLE removed_links(x TEXT)") }
        val before = rows(copy).mapValues { (_, t) -> t.columns to t.rows }

        val db = newDb(copy)
        assertFailsWith<SQLiteException> { db.writableDatabase }
        db.close()

        assertEquals(before, rows(copy).mapValues { (_, t) -> t.columns to t.rows })
        SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READONLY).use { assertEquals(1, it.userVersion()) }
    }

    private fun cell(c: android.database.Cursor, i: Int): String? =
        if (c.getType(i) == android.database.Cursor.FIELD_TYPE_BLOB) c.getBlob(i).joinToString("") { "%02x".format(it) } else c.getString(i)

    private class Table(val columns: List<String>, val rows: List<List<String?>>)

    private fun rows(file: File): Map<String, Table> =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'", null)
                .use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
            tables.associateWith { table ->
                val columns = db.rawQuery("PRAGMA table_info($table)", null).use { c ->
                    generateSequence { if (c.moveToNext()) c.getString(1) else null }.toList()
                }
                val data = db.rawQuery("SELECT ${columns.joinToString(",")} FROM $table ORDER BY rowid", null).use { c ->
                    generateSequence { if (c.moveToNext()) (0 until c.columnCount).map { cell(c, it) } else null }.toList()
                }
                Table(columns, data)
            }
        }
}
