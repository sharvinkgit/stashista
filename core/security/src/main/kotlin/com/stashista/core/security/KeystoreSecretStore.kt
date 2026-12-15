package com.stashista.core.security

import android.security.keystore.KeyPermanentlyInvalidatedException
import com.stashista.core.model.Failure
import com.stashista.core.model.Outcome
import com.stashista.core.model.SecretPurpose
import com.stashista.core.model.SecretRead
import com.stashista.core.model.SecretStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * [SecretStore] backed by one AES-256-GCM Keystore key per [SecretPurpose] (SECURITY_PLAN 6.1).
 *
 * - Nothing is ever deleted because of an error. A temporary Keystore error gives [SecretRead.TryAgain] or
 *   [Failure.SECRET_BUSY]. A missing key or a failed tag check gives [SecretRead.Lost]; the caller keeps the row.
 * - A key is created only by [seal], when none exists. One lock per purpose stops two first saves from each
 *   creating a key, which would make the first value unreadable.
 * - Values, places and exception messages are never logged or put into a result.
 */
class KeystoreSecretStore internal constructor(
    private val keys: SecretKeys,
    private val dispatcher: CoroutineDispatcher,
) : SecretStore {

    constructor() : this(AndroidKeystoreKeys(), Dispatchers.IO)

    private val locks = SecretPurpose.entries.associateWith { Mutex() }

    override suspend fun seal(purpose: SecretPurpose, place: String, plain: String): Outcome<ByteArray> {
        val aad = SealedValue.aad(purpose, place)
        return withContext(dispatcher) {
            locks.getValue(purpose).withLock {
                val plainBytes = plain.toByteArray(Charsets.UTF_8)
                try {
                    Outcome.Ok(encrypt(keyForSealing(purpose), aad, plainBytes))
                } catch (e: KeyPermanentlyInvalidatedException) {
                    // Every value under this key is already unreadable, so a new key loses nothing more.
                    // Our keys need no screen lock, so this should not happen; it is handled anyway.
                    retrySealWithNewKey(purpose, aad, plainBytes)
                } catch (e: Exception) {
                    Outcome.Failed(Failure.SECRET_BUSY)
                } finally {
                    plainBytes.fill(0)
                }
            }
        }
    }

    override suspend fun open(purpose: SecretPurpose, place: String, sealed: ByteArray): SecretRead {
        val aad = SealedValue.aad(purpose, place)
        val parts = SealedValue.split(sealed) ?: return SecretRead.Lost
        return withContext(dispatcher) {
            try {
                val key = keys.existing(purpose.alias) ?: return@withContext SecretRead.Lost
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(SealedValue.TAG_BITS, parts.nonce))
                cipher.updateAAD(aad)
                val plainBytes = cipher.doFinal(parts.cipherText)
                try {
                    SecretRead.Ok(String(plainBytes, Charsets.UTF_8))
                } finally {
                    plainBytes.fill(0)
                }
            } catch (e: AEADBadTagException) {
                SecretRead.Lost // wrong place, wrong key or changed bytes
            } catch (e: KeyPermanentlyInvalidatedException) {
                SecretRead.Lost
            } catch (e: Exception) {
                SecretRead.TryAgain // Keystore busy or failing: keep everything and ask again later
            }
        }
    }

    /** Throws if the Keystore refuses; the caller (Shred) then reports this part as incomplete. */
    override suspend fun destroy(purpose: SecretPurpose) {
        withContext(dispatcher) {
            locks.getValue(purpose).withLock { keys.delete(purpose.alias) }
        }
    }

    private fun keyForSealing(purpose: SecretPurpose): SecretKey =
        keys.existing(purpose.alias) ?: keys.create(purpose.alias)

    private fun retrySealWithNewKey(purpose: SecretPurpose, aad: ByteArray, plainBytes: ByteArray): Outcome<ByteArray> =
        try {
            keys.delete(purpose.alias)
            Outcome.Ok(encrypt(keys.create(purpose.alias), aad, plainBytes))
        } catch (e: Exception) {
            Outcome.Failed(Failure.SECRET_BUSY)
        }

    private fun encrypt(key: SecretKey, aad: ByteArray, plainBytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key) // no nonce passed: the Keystore chooses a fresh one
        cipher.updateAAD(aad)
        val cipherText = cipher.doFinal(plainBytes)
        val nonce = cipher.iv ?: error("no nonce")
        return SealedValue.join(nonce, cipherText)
    }

    internal companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"

        val SecretPurpose.alias: String
            get() = when (this) {
                SecretPurpose.API_KEYS -> "stashista.apikeys.v1"
                SecretPurpose.PERSONAL_DETAILS -> "stashista.personal.v1"
            }
    }
}
