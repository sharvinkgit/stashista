package com.stashista.core.security

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.stashista.core.model.Outcome
import com.stashista.core.model.SecretPurpose
import com.stashista.core.model.SecretRead
import com.stashista.core.model.ShredPart
import com.stashista.core.model.ShredResult
import com.stashista.core.security.KeystoreSecretStore.Companion.alias
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore

/** The real Keystore: a shred of one part destroys that part's key only, and what is left on disk cannot be read any more. */
@RunWith(AndroidJUnit4::class)
class ShredKeystoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = KeystoreSecretStore()

    private fun has(purpose: SecretPurpose) = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.containsAlias(purpose.alias)

    @Test
    fun onlyTheChosenKeyGoes() = runBlocking {
        val key = (store.seal(SecretPurpose.API_KEYS, "api_keys/1/v1", "test-key-not-real") as Outcome.Ok).value
        val detail = (store.seal(SecretPurpose.PERSONAL_DETAILS, "personal_details/1/v1", "Pune") as Outcome.Ok).value
        val folder = File(context.cacheDir, "shred_test").apply { mkdirs() }
        File(folder, "key").writeBytes(key)
        val service = AndroidShredService(context, store, listOf(FolderShredTarget(setOf(ShredPart.API_KEYS), { folder })), {})

        assertEquals(ShredResult.Done, service.shred(setOf(ShredPart.API_KEYS)))
        assertFalse(has(SecretPurpose.API_KEYS))
        assertTrue(has(SecretPurpose.PERSONAL_DETAILS))
        assertEquals(0, folder.list()!!.size)
        assertEquals("a copy of the old bytes is useless", SecretRead.Lost, store.open(SecretPurpose.API_KEYS, "api_keys/1/v1", key))
        assertEquals(SecretRead.Ok("Pune"), store.open(SecretPurpose.PERSONAL_DETAILS, "personal_details/1/v1", detail))
        SecretPurpose.entries.forEach { store.destroy(it) }
    }
}
