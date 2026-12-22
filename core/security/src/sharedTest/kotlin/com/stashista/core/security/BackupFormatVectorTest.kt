package com.stashista.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

/**
 * Fixed values made by another program (Node.js crypto) from SECURITY_PLAN 5.2 alone. Runs on the PC and on a phone, whose
 * cryptography is another library. If it fails, old backups can no longer be opened.
 */
class BackupFormatVectorTest {
    private val device = "0123456789abcdef"
    private val header = (
        "895354424b0d0a1a0101000927c0101112131415161718191a1b1c1d1e1f404142434445464748494a4b4c4d4e4f" +
            "5ce617fc7071727374757600010000000000"
        ).chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun keysPiecesAndSumAreTheOnesOfTheDescription() {
        BackupLayout.checkStart(header, header.size)
        BackupLayout.checkFields(header)
        assertTrue(BackupLayout.isFromThisPhone(header, device))
        assertFalse(BackupLayout.isFromThisPhone(header, "0123456789abcdee"))

        // A long s, Telugu and full-width digits: only right if the password is put into one form (NFKC) and into UTF-8.
        val key = BackupLayout.fileKey("Pa\u017fs-\u0c05\u0c2e\u0c4d\u0c2e-\uFF11\uFF12\uFF13".toCharArray(), header, device)
        assertEquals("68d90418719adef813eea0320407df337a0b73ae82b91ce42af5d68bb12dea61", key.hex())

        val out = ByteArrayOutputStream()
        PieceWriter(header, key) { out }.use { pieces ->
            pieces.write(ByteArray(150_000) { (it * 31 + (it shr 8)).toByte() }) // three pieces
            pieces.finish()
        }
        val file = out.toByteArray()
        assertEquals(150_144, file.size)
        assertEquals("627560451ff3397f16710a9948ad4e26a6a317e303ce7f23605ea34636199e06", file.copyOfRange(file.size - 32, file.size).hex())
        assertEquals(MessageDigest.getInstance("SHA-256").digest(file.copyOf(file.size - 32)).hex(), file.copyOfRange(file.size - 32, file.size).hex())
    }
}
