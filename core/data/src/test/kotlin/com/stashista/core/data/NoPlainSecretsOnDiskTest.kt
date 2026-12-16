package com.stashista.core.data

import kotlinx.coroutines.flow.first
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * The key must not be readable in the database file or its journal. The test seal does not encrypt, so it is wrapped here
 * in a store that scrambles the bytes the way a real one hides them; the point is that the repository never writes the
 * key itself anywhere else (columns, nickname, last4 beyond 4 characters, cache, queue, usage).
 */
@RunWith(RobolectricTestRunner::class)
class NoPlainSecretsOnDiskTest {
    private val testKey = "gsk_PLAINSECRETMARKER_0123456789"

    private fun filesOf(dbFile: File) = dbFile.parentFile!!.listFiles().orEmpty().filter { it.name.startsWith(dbFile.name) }

    @Test
    fun theKeyIsNotInAnyDatabaseFile() {
        val file = tempFile()
        val db = newDb(file)
        try {
            val store = ScramblingSecretStore()
            val repo = SqliteAiKeyRepository(db, store)
            kotlinx.coroutines.runBlocking {
                repo.add("groq", "mine", testKey)
            }
            val files = filesOf(file)
            assertTrue(files.isNotEmpty())
            val needle = testKey.encodeToByteArray()
            val marker = "PLAINSECRETMARKER".encodeToByteArray()
            for (f in files) {
                val bytes = f.readBytes()
                assertFalse("${f.name} holds the key", indexOf(bytes, needle) >= 0)
                assertFalse("${f.name} holds part of the key", indexOf(bytes, marker) >= 0)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun noPrefsFileOfTheAppHoldsTheKey() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val db = newDb()
        try {
            kotlinx.coroutines.runBlocking { SqliteAiKeyRepository(db, ScramblingSecretStore()).add("groq", "mine", testKey) }
            val needle = testKey.encodeToByteArray()
            val dirs = listOf(File(ctx.applicationInfo.dataDir, "shared_prefs"), ctx.filesDir, ctx.cacheDir)
            dirs.flatMap { it.walkTopDown().filter(File::isFile).toList() }.forEach {
                assertFalse("${it.path} holds the key", indexOf(it.readBytes(), needle) >= 0)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun listsAndFailuresNeverShowTheKey() {
        val db = newDb()
        try {
            kotlinx.coroutines.runBlocking {
                val store = ScramblingSecretStore()
                val repo = SqliteAiKeyRepository(db, store)
                val id = (repo.add("groq", "mine", testKey) as com.stashista.core.model.Outcome.Ok).value
                assertFalse(repo.observeAll().first().toString().contains(testKey))
                val failing = com.stashista.core.model.fake.FakeSecretStore().apply { sealFailure = com.stashista.core.model.Failure.SECRET_BUSY }
                assertFalse(SqliteAiKeyRepository(db, failing).add("groq", "n", testKey).toString().contains(testKey))
                val lost = com.stashista.core.model.fake.FakeSecretStore() // never sealed this row: opening says Lost
                assertFalse(SqliteAiKeyRepository(db, lost).secret(id).toString().contains(testKey))
                assertTrue(SqliteAiKeyRepository(db, lost).secret(id) is com.stashista.core.model.Outcome.Failed)
                assertFalse(SecretBusyException().toString().contains(testKey))
            }
        } finally {
            db.close()
        }
    }

    private fun indexOf(hay: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..hay.size - needle.size) {
            for (j in needle.indices) if (hay[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }

    private class ScramblingSecretStore : com.stashista.core.model.SecretStore {
        override suspend fun seal(purpose: com.stashista.core.model.SecretPurpose, place: String, plain: String) =
            com.stashista.core.model.Outcome.Ok(plain.encodeToByteArray().map { (it.toInt() xor 0x5A).toByte() }.toByteArray())

        override suspend fun open(purpose: com.stashista.core.model.SecretPurpose, place: String, sealed: ByteArray) =
            com.stashista.core.model.SecretRead.Ok(sealed.map { (it.toInt() xor 0x5A).toByte() }.toByteArray().decodeToString())

        override suspend fun destroy(purpose: com.stashista.core.model.SecretPurpose) = Unit
    }
}
