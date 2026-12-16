package com.stashista.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * The only place that talks to the Keystore about keys. Tests wrap it to make the Keystore fail.
 * Every call may block: callers run it off the main thread.
 */
internal interface SecretKeys {
    /** Null when there is no key under [alias]. */
    fun existing(alias: String): SecretKey?
    fun create(alias: String): SecretKey
    fun delete(alias: String)
}

internal class AndroidKeystoreKeys : SecretKeys {
    private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    override fun existing(alias: String): SecretKey? = keyStore().getKey(alias, null) as? SecretKey

    override fun create(alias: String): SecretKey {
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            // The Keystore picks every nonce; we never pass our own when encrypting.
            .setRandomizedEncryptionRequired(true)
            // Not tied to the screen lock or fingerprints: changing those must not destroy the user's data,
            // and background AI work runs while the phone is locked (SECURITY_PLAN 6.1).
            .setUserAuthenticationRequired(false)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
            .apply { init(spec) }
            .generateKey()
    }

    override fun delete(alias: String) {
        val store = keyStore()
        if (store.containsAlias(alias)) store.deleteEntry(alias)
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
    }
}
