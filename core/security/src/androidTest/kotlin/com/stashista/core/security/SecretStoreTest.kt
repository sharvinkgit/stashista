package com.stashista.core.security

import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stashista.core.model.Failure
import com.stashista.core.model.Outcome
import com.stashista.core.model.SecretPurpose
import com.stashista.core.model.SecretRead
import com.stashista.core.security.KeystoreSecretStore.Companion.alias
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.ProviderException
import javax.crypto.SecretKey

/** Runs against the real Android Keystore of the test app (SECURITY_PLAN 6.1). */
@RunWith(AndroidJUnit4::class)
class SecretStoreTest {
    private val store = KeystoreSecretStore()
    private val apiPlace = "ai_keys/0f3a/secret"
    private val personalPlace = "personal_details/77c1/secret"

    /** The real Keystore, with failures that a test can switch on, and a record of the calling thread. */
    private class FlakyKeys(private val real: SecretKeys = AndroidKeystoreKeys()) : SecretKeys {
        var failing: Exception? = null
        var calledOnMain = false

        private fun check() {
            if (Looper.myLooper() == Looper.getMainLooper()) calledOnMain = true
            failing?.let { throw it }
        }

        override fun existing(alias: String): SecretKey? = check().let { real.existing(alias) }
        override fun create(alias: String): SecretKey = check().let { real.create(alias) }
        override fun delete(alias: String) = check().let { real.delete(alias) }
    }

    private fun keystore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun Outcome<ByteArray>.bytes(): ByteArray = (this as Outcome.Ok).value

    @Before
    @After
    fun removeKeys() = runBlocking {
        SecretPurpose.entries.forEach { store.destroy(it) }
    }

    @Test
    fun roundTripForBothPurposes() = runBlocking {
        val key = store.seal(SecretPurpose.API_KEYS, apiPlace, "gsk_example_only").bytes()
        val detail = store.seal(SecretPurpose.PERSONAL_DETAILS, personalPlace, "అమ్మ, 12-B Gandhi Nagar").bytes()
        assertEquals(SecretRead.Ok("gsk_example_only"), store.open(SecretPurpose.API_KEYS, apiPlace, key))
        assertEquals(SecretRead.Ok("అమ్మ, 12-B Gandhi Nagar"), store.open(SecretPurpose.PERSONAL_DETAILS, personalPlace, detail))
        assertEquals(1.toByte(), key[0])
        assertEquals(1 + 12 + "gsk_example_only".length + 16, key.size)
    }

    @Test
    fun eachPurposeHasItsOwnHardwareKey() = runBlocking {
        store.seal(SecretPurpose.API_KEYS, apiPlace, "a")
        store.seal(SecretPurpose.PERSONAL_DETAILS, personalPlace, "b")
        val ks = keystore()
        assertNotNull(ks.getKey(SecretPurpose.API_KEYS.alias, null))
        assertNotNull(ks.getKey(SecretPurpose.PERSONAL_DETAILS.alias, null))
    }

    @Test
    fun keystoreChoosesAFreshNonceEachTime() = runBlocking {
        val a = store.seal(SecretPurpose.API_KEYS, apiPlace, "same").bytes()
        val b = store.seal(SecretPurpose.API_KEYS, apiPlace, "same").bytes()
        assertFalse(a.copyOfRange(1, 13).contentEquals(b.copyOfRange(1, 13)))
    }

    @Test
    fun valueMovedToAnotherRowIsLost() = runBlocking {
        val sealed = store.seal(SecretPurpose.API_KEYS, apiPlace, "secret").bytes()
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.API_KEYS, "ai_keys/9999/secret", sealed))
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.API_KEYS, "ai_keys/0f3a/nickname", sealed))
        // The right place still works: the failed reads changed nothing.
        assertEquals(SecretRead.Ok("secret"), store.open(SecretPurpose.API_KEYS, apiPlace, sealed))
    }

    @Test
    fun valueMovedToAnotherPurposeIsLost() = runBlocking {
        store.seal(SecretPurpose.PERSONAL_DETAILS, personalPlace, "x") // so the other key exists
        val sealed = store.seal(SecretPurpose.API_KEYS, apiPlace, "secret").bytes()
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.PERSONAL_DETAILS, apiPlace, sealed))
    }

    @Test
    fun changedOrCutBytesAreLost() = runBlocking {
        val sealed = store.seal(SecretPurpose.API_KEYS, apiPlace, "secret").bytes()
        for (i in sealed.indices) {
            val changed = sealed.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
            assertEquals("byte $i", SecretRead.Lost, store.open(SecretPurpose.API_KEYS, apiPlace, changed))
        }
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.API_KEYS, apiPlace, sealed.copyOf(sealed.size - 1)))
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.API_KEYS, apiPlace, ByteArray(0)))
    }

    @Test
    fun lostKeyReadsAsLostAndOpenDoesNotMakeAKey() = runBlocking {
        val sealed = store.seal(SecretPurpose.API_KEYS, apiPlace, "secret").bytes()
        keystore().deleteEntry(SecretPurpose.API_KEYS.alias) // as if Android had lost it
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.API_KEYS, apiPlace, sealed))
        assertNull("open must never create a key", keystore().getKey(SecretPurpose.API_KEYS.alias, null))
        // Saving a new value makes a new key; the old value stays Lost.
        val fresh = store.seal(SecretPurpose.API_KEYS, apiPlace, "new").bytes()
        assertEquals(SecretRead.Ok("new"), store.open(SecretPurpose.API_KEYS, apiPlace, fresh))
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.API_KEYS, apiPlace, sealed))
    }

    @Test
    fun destroyRemovesOnlyThatPurpose() = runBlocking {
        val key = store.seal(SecretPurpose.API_KEYS, apiPlace, "a").bytes()
        val detail = store.seal(SecretPurpose.PERSONAL_DETAILS, personalPlace, "b").bytes()
        store.destroy(SecretPurpose.API_KEYS)
        assertNull(keystore().getKey(SecretPurpose.API_KEYS.alias, null))
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.API_KEYS, apiPlace, key))
        assertEquals(SecretRead.Ok("b"), store.open(SecretPurpose.PERSONAL_DETAILS, personalPlace, detail))
        store.destroy(SecretPurpose.API_KEYS) // twice is fine (Shred may run again after a crash)
    }

    @Test
    fun temporaryErrorOnOpenGivesTryAgainAndKeepsTheKey() = runBlocking {
        val keys = FlakyKeys()
        val flaky = KeystoreSecretStore(keys, Dispatchers.IO)
        val sealed = flaky.seal(SecretPurpose.API_KEYS, apiPlace, "secret").bytes()
        for (error in listOf(KeyStoreException("busy"), ProviderException("keystore daemon"))) {
            keys.failing = error
            assertEquals(SecretRead.TryAgain, flaky.open(SecretPurpose.API_KEYS, apiPlace, sealed))
        }
        keys.failing = null
        assertNotNull(keystore().getKey(SecretPurpose.API_KEYS.alias, null))
        assertEquals(SecretRead.Ok("secret"), flaky.open(SecretPurpose.API_KEYS, apiPlace, sealed))
    }

    @Test
    fun temporaryErrorOnSealIsBusyAndKeepsTheOldKey() = runBlocking {
        val keys = FlakyKeys()
        val flaky = KeystoreSecretStore(keys, Dispatchers.IO)
        val old = flaky.seal(SecretPurpose.API_KEYS, apiPlace, "old").bytes()
        keys.failing = KeyStoreException("busy")
        assertEquals(Outcome.Failed(Failure.SECRET_BUSY), flaky.seal(SecretPurpose.API_KEYS, apiPlace, "new"))
        keys.failing = null
        assertEquals(SecretRead.Ok("old"), flaky.open(SecretPurpose.API_KEYS, apiPlace, old))
    }

    @Test
    fun firstSavesAtTheSameTimeShareOneKey() = runBlocking {
        val sealed = (1..8).map { n ->
            async(Dispatchers.Default) { n to store.seal(SecretPurpose.API_KEYS, "ai_keys/$n/secret", "value $n").bytes() }
        }.awaitAll()
        for ((n, bytes) in sealed) {
            assertEquals(SecretRead.Ok("value $n"), store.open(SecretPurpose.API_KEYS, "ai_keys/$n/secret", bytes))
        }
    }

    @Test
    fun keystoreIsNeverCalledOnTheMainThread() = runBlocking {
        val keys = FlakyKeys()
        val onIo = KeystoreSecretStore(keys, Dispatchers.IO)
        withContext(Dispatchers.Main) {
            val sealed = onIo.seal(SecretPurpose.API_KEYS, apiPlace, "v").bytes()
            onIo.open(SecretPurpose.API_KEYS, apiPlace, sealed)
            onIo.destroy(SecretPurpose.API_KEYS)
        }
        assertFalse(keys.calledOnMain)
    }
}
