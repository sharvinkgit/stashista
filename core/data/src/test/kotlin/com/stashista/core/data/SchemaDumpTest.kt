package com.stashista.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class SchemaDumpTest {
    @Test
    fun freshInstallMatchesTheCommittedDump() {
        val db = newDb()
        try {
            val expected = File(System.getProperty("user.dir"), "src/test/resources/db/schema-v${StashistaDatabase.VERSION}.txt").readText()
            assertEquals(expected, schemaDump(db.writableDatabase))
        } finally {
            db.close()
        }
    }

    @Test
    fun databaseIsSetUpAsTheSecurityPlanAsks() {
        val db = newDb()
        try {
            val sqlite = db.writableDatabase
            assertEquals("wal", sqlite.pragma("journal_mode"))
            assertEquals("1", sqlite.pragma("foreign_keys"))
            assertEquals("1", sqlite.pragma("secure_delete"))
            assertEquals(StashistaDatabase.VERSION, sqlite.userVersion())
        } finally {
            db.close()
        }
    }

    @Test
    fun schemaUsesNothingNewerThanSqlite318() {
        val text = (Schema.V1 + Schema.V2).joinToString("\n").uppercase()
        assertFalse("DO UPDATE" in text)
        assertFalse("RETURNING" in text)
        assertFalse(Regex("""\bOVER\s*\(""").containsMatchIn(text))
    }
}
