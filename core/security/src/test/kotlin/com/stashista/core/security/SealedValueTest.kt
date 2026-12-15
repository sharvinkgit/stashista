package com.stashista.core.security

import com.stashista.core.model.SecretPurpose
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SealedValueTest {
    private val nonce = ByteArray(12) { (it + 1).toByte() }
    private val cipherText = ByteArray(20) { (100 + it).toByte() } // 4 bytes of text + 16 of tag

    @Test
    fun `join writes version then nonce then ciphertext`() {
        val sealed = SealedValue.join(nonce, cipherText)
        assertEquals(1 + 12 + 20, sealed.size)
        assertEquals(1.toByte(), sealed[0])
        assertArrayEquals(nonce, sealed.copyOfRange(1, 13))
        assertArrayEquals(cipherText, sealed.copyOfRange(13, sealed.size))
    }

    @Test
    fun `split reverses join`() {
        val parts = SealedValue.split(SealedValue.join(nonce, cipherText))!!
        assertArrayEquals(nonce, parts.nonce)
        assertArrayEquals(cipherText, parts.cipherText)
    }

    @Test
    fun `split accepts the shortest value, an empty secret`() {
        val parts = SealedValue.split(SealedValue.join(nonce, ByteArray(16)))!!
        assertEquals(16, parts.cipherText.size)
    }

    @Test
    fun `split rejects empty and cut-short input`() {
        val sealed = SealedValue.join(nonce, ByteArray(16))
        assertNull(SealedValue.split(ByteArray(0)))
        for (length in 1 until sealed.size) {
            assertNull("length $length", SealedValue.split(sealed.copyOf(length)))
        }
    }

    @Test
    fun `split rejects every other version byte`() {
        val sealed = SealedValue.join(nonce, cipherText)
        for (version in 0..255) {
            if (version == 1) continue
            val changed = sealed.copyOf().also { it[0] = version.toByte() }
            assertNull("version $version", SealedValue.split(changed))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `join refuses a nonce of another size`() {
        SealedValue.join(ByteArray(16), cipherText)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `join refuses ciphertext without room for the tag`() {
        SealedValue.join(nonce, ByteArray(15))
    }

    @Test
    fun `aad differs by place and by purpose`() {
        val a = SealedValue.aad(SecretPurpose.API_KEYS, "ai_keys/abc/secret")
        assertFalse(a.contentEquals(SealedValue.aad(SecretPurpose.API_KEYS, "ai_keys/abd/secret")))
        assertFalse(a.contentEquals(SealedValue.aad(SecretPurpose.PERSONAL_DETAILS, "ai_keys/abc/secret")))
        assertArrayEquals(a, SealedValue.aad(SecretPurpose.API_KEYS, "ai_keys/abc/secret"))
    }

    @Test
    fun `aad cannot be confused by a separator inside the place`() {
        // The separator is a control character, which a place may not contain.
        assertFalse(SealedValue.isValidPlace("a\u0000b"))
    }

    @Test
    fun `place must be visible text of sensible length`() {
        assertTrue(SealedValue.isValidPlace("personal_details/x/secret"))
        assertFalse(SealedValue.isValidPlace(""))
        assertFalse(SealedValue.isValidPlace("   "))
        assertFalse(SealedValue.isValidPlace("a\nb"))
        assertFalse(SealedValue.isValidPlace("a".repeat(SealedValue.MAX_PLACE_CHARS + 1)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `aad refuses a blank place`() {
        SealedValue.aad(SecretPurpose.API_KEYS, " ")
    }
}
