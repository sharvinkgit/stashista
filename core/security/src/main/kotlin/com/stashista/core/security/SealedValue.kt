package com.stashista.core.security

import com.stashista.core.model.SecretPurpose

/**
 * Stored layout of one secret (SECURITY_PLAN 6.1): `version(1) | nonce(12) | ciphertext + tag(16)`.
 * Pure Kotlin, so it is tested on the PC.
 */
internal object SealedValue {
    const val VERSION: Byte = 1
    const val NONCE_BYTES = 12
    const val TAG_BYTES = 16
    const val TAG_BITS = TAG_BYTES * 8
    private const val HEADER_BYTES = 1 + NONCE_BYTES

    /** Longest accepted place; real places are "table/secretId/column", far shorter. */
    const val MAX_PLACE_CHARS = 200

    class Parts(val nonce: ByteArray, val cipherText: ByteArray)

    fun join(nonce: ByteArray, cipherText: ByteArray): ByteArray {
        require(nonce.size == NONCE_BYTES) { "nonce must be $NONCE_BYTES bytes" }
        require(cipherText.size >= TAG_BYTES) { "ciphertext must hold the tag" }
        val out = ByteArray(HEADER_BYTES + cipherText.size)
        out[0] = VERSION
        nonce.copyInto(out, destinationOffset = 1)
        cipherText.copyInto(out, destinationOffset = HEADER_BYTES)
        return out
    }

    /** Null when the bytes cannot be a version 1 value: empty, cut short, or another version. */
    fun split(sealed: ByteArray): Parts? {
        if (sealed.size < HEADER_BYTES + TAG_BYTES) return null
        if (sealed[0] != VERSION) return null
        return Parts(
            nonce = sealed.copyOfRange(1, HEADER_BYTES),
            cipherText = sealed.copyOfRange(HEADER_BYTES, sealed.size),
        )
    }

    /**
     * Authenticated data. The purpose is included as well as the place, so a value cannot be moved
     * to another row, column or purpose without failing its tag check.
     */
    fun aad(purpose: SecretPurpose, place: String): ByteArray {
        require(isValidPlace(place)) { "place must be 1 to $MAX_PLACE_CHARS visible characters" }
        return "stashista-secret-v1\u0000${purpose.name}\u0000$place".toByteArray(Charsets.UTF_8)
    }

    fun isValidPlace(place: String): Boolean =
        place.isNotBlank() && place.length <= MAX_PLACE_CHARS && place.none { it.isISOControl() }
}
