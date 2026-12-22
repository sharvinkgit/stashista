package com.stashista.core.data

import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.security.MessageDigest

/**
 * `v1.db` is FROZEN since the first signed APK (P2-19, PLAN "Upgrades"): real users' databases look like it, so it must never be
 * made again. A schema change raises the version, adds a migration and a new `v2.db`; it never edits this file.
 */
@RunWith(RobolectricTestRunner::class)
class FrozenFixtureTest {
    private val dir = File(System.getProperty("user.dir"), "src/test/resources/db")

    @Test
    fun v1FileBytesNeverChange() {
        val sha = MessageDigest.getInstance("SHA-256").digest(File(dir, "v1.db").readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals("v1.db is frozen: do not regenerate it. Add v2.db and a migration instead.", V1_SHA256, sha)
    }

    @Test
    fun schemaOfV1MatchesItsDump() {
        val dump = File(dir, "schema-v1.txt").readText().replace("\r\n", "\n")
        // Opened without the app's code, which would upgrade it.
        val copy = tempFile().also { File(dir, "v1.db").copyTo(it, overwrite = true) }
        SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READONLY).use { assertEquals(dump, schemaDump(it)) }
    }

    private companion object {
        const val V1_SHA256 = "bab3657f7fe98e13cc1965e202f8b63e0ba25a91dd98123c1a0ac6e3d0391ed0"
    }
}
