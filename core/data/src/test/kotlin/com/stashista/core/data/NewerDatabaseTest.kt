package com.stashista.core.data

import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NewerDatabaseTest {
    @Test
    fun aNewerFileIsRefusedAndKept() {
        val file = tempFile()
        SQLiteDatabase.openOrCreateDatabase(file, null).use {
            it.execSQL("CREATE TABLE precious(x TEXT)")
            it.execSQL("INSERT INTO precious VALUES('keep me')")
            it.version = StashistaDatabase.VERSION + 4
        }
        val size = file.length()

        val db = newDb(file)
        val error = assertFailsWith<DatabaseTooNewException> { db.writableDatabase }
        assertEquals(StashistaDatabase.VERSION + 4, error.found)
        assertTrue(error.message!!.contains("newer version"))
        db.close()

        assertTrue(file.exists())
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use {
            assertEquals(StashistaDatabase.VERSION + 4, it.userVersion())
            assertEquals(1L, it.count("precious"))
        }
        assertTrue(file.length() >= size)
    }
}
