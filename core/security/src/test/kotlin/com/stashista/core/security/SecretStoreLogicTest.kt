package com.stashista.core.security

import com.stashista.core.model.Failure
import com.stashista.core.model.Outcome
import com.stashista.core.model.SecretPurpose
import com.stashista.core.model.SecretRead
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyStoreException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * The store's rules with a software key on the PC. The real Keystore is covered by SecretStoreTest (androidTest).
 */
class SecretStoreLogicTest {
    private class SoftwareKeys : SecretKeys {
        val stored = mutableMapOf<String, SecretKey>()
        var creates = 0
        var failNext = 0

        private fun maybeFail() {
            if (failNext > 0) {
                failNext--
                throw KeyStoreException("busy")
            }
        }

        override fun existing(alias: String): SecretKey? {
            maybeFail()
            return stored[alias]
        }

        override fun create(alias: String): SecretKey {
            maybeFail()
            creates++
            return KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { stored[alias] = it }
        }

        override fun delete(alias: String) {
            maybeFail()
            stored.remove(alias)
        }
    }

    private val keys = SoftwareKeys()
    private val place = "ai_keys/k1/secret"

    private fun store(dispatcher: kotlinx.coroutines.CoroutineDispatcher) = KeystoreSecretStore(keys, dispatcher)

    private fun Outcome<ByteArray>.bytes(): ByteArray = (this as Outcome.Ok).value

    @Test
    fun `round trip and value layout`() = runTest {
        val store = store(StandardTestDispatcher(testScheduler))
        val sealed = store.seal(SecretPurpose.API_KEYS, place, "gsk_test_value").bytes()
        assertEquals(1.toByte(), sealed[0])
        assertEquals(1 + 12 + "gsk_test_value".length + 16, sealed.size)
        assertEquals(SecretRead.Ok("gsk_test_value"), store.open(SecretPurpose.API_KEYS, place, sealed))
    }

    @Test
    fun `another place, purpose or changed byte reads as Lost`() = runTest {
        val store = store(StandardTestDispatcher(testScheduler))
        val sealed = store.seal(SecretPurpose.API_KEYS, place, "v").bytes()
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.API_KEYS, "ai_keys/k2/secret", sealed))
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.PERSONAL_DETAILS, place, sealed))
        for (i in sealed.indices) {
            val changed = sealed.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertEquals("byte $i", SecretRead.Lost, store.open(SecretPurpose.API_KEYS, place, changed))
        }
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.API_KEYS, place, sealed.copyOf(sealed.size - 1)))
    }

    @Test
    fun `temporary error on open gives TryAgain and changes nothing`() = runTest {
        val store = store(StandardTestDispatcher(testScheduler))
        val sealed = store.seal(SecretPurpose.API_KEYS, place, "v").bytes()
        keys.failNext = 1
        assertEquals(SecretRead.TryAgain, store.open(SecretPurpose.API_KEYS, place, sealed))
        assertEquals(1, keys.creates)
        assertEquals(SecretRead.Ok("v"), store.open(SecretPurpose.API_KEYS, place, sealed))
    }

    @Test
    fun `temporary error on seal fails as busy and keeps the old key`() = runTest {
        val store = store(StandardTestDispatcher(testScheduler))
        val first = store.seal(SecretPurpose.API_KEYS, place, "old").bytes()
        keys.failNext = 1
        assertEquals(Outcome.Failed(Failure.SECRET_BUSY), store.seal(SecretPurpose.API_KEYS, "ai_keys/k2/secret", "new"))
        assertEquals(1, keys.creates)
        assertEquals(SecretRead.Ok("old"), store.open(SecretPurpose.API_KEYS, place, first))
    }

    @Test
    fun `a key is made only by seal, and only when missing`() = runTest {
        val store = store(StandardTestDispatcher(testScheduler))
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.API_KEYS, place, ByteArray(40).also { it[0] = 1 }))
        assertEquals(0, keys.creates)
        store.seal(SecretPurpose.API_KEYS, place, "a")
        store.seal(SecretPurpose.API_KEYS, place, "b")
        assertEquals(1, keys.creates)
    }

    @Test
    fun `destroy makes old values Lost and a new seal works`() = runTest {
        val store = store(StandardTestDispatcher(testScheduler))
        val apiKey = store.seal(SecretPurpose.API_KEYS, place, "a").bytes()
        val detail = store.seal(SecretPurpose.PERSONAL_DETAILS, "personal_details/p1/secret", "b").bytes()
        store.destroy(SecretPurpose.API_KEYS)
        assertEquals(SecretRead.Lost, store.open(SecretPurpose.API_KEYS, place, apiKey))
        assertEquals(SecretRead.Ok("b"), store.open(SecretPurpose.PERSONAL_DETAILS, "personal_details/p1/secret", detail))
        val again = store.seal(SecretPurpose.API_KEYS, place, "c").bytes()
        assertEquals(SecretRead.Ok("c"), store.open(SecretPurpose.API_KEYS, place, again))
    }

    @Test
    fun `two seals of the same text differ`() = runTest {
        val store = store(StandardTestDispatcher(testScheduler))
        val a = store.seal(SecretPurpose.API_KEYS, place, "same").bytes()
        val b = store.seal(SecretPurpose.API_KEYS, place, "same").bytes()
        assertFalse(a.contentEquals(b))
    }

    @Test
    fun `sealed bytes do not contain the plain text`() = runTest {
        val store = store(StandardTestDispatcher(testScheduler))
        val secret = "gsk_ABCDEFGHIJKLMNOP"
        val sealed = store.seal(SecretPurpose.API_KEYS, place, secret).bytes()
        assertTrue(String(sealed, Charsets.ISO_8859_1).indexOf("ABCDEFGH") < 0)
    }

    @Test
    fun `non-ASCII text survives`() = runTest {
        val store = store(StandardTestDispatcher(testScheduler))
        val text = "అమ్మ, 12-B Gandhi Nagar 🏠"
        val sealed = store.seal(SecretPurpose.PERSONAL_DETAILS, "personal_details/p1/secret", text).bytes()
        assertEquals(SecretRead.Ok(text), store.open(SecretPurpose.PERSONAL_DETAILS, "personal_details/p1/secret", sealed))
    }
}
