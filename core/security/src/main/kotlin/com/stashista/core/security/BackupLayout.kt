package com.stashista.core.security

import com.stashista.core.model.BackupContentException
import com.stashista.core.model.BackupError
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The file layout and keys of a backup, exactly as in SECURITY_PLAN 5.2: a 64-byte header, then AES-256-GCM pieces (the STREAM
 * method, with the nonce layout of Google Tink's streaming AES-GCM), then a SHA-256 that only tells damage from a wrong password.
 */
internal object BackupLayout {
    const val HEADER = 64
    const val PIECE = 65_536
    const val TAG = 16
    const val DIGEST = 32
    const val MAX_FILE = 256L * 1024 * 1024
    private const val ROUNDS = 600_000
    private const val ROUNDS_AT = 10
    private const val PASSWORD_SALT_AT = 14
    private const val DEVICE_SALT_AT = 30
    private const val DEVICE_CHECK_AT = 46
    private const val DEVICE_CHECK = 4
    private const val PREFIX_AT = 50
    private const val PREFIX = 7
    private const val PIECE_AT = 57
    private const val RESERVED_AT = 61
    private const val SALT = 16
    private val MAGIC = byteArrayOf(0x89.toByte(), 0x53, 0x54, 0x42, 0x4B, 0x0D, 0x0A, 0x1A)

    fun fail(error: BackupError): Nothing = throw BackupContentException(error)

    /** New salts for every file, so no key and nonce are ever used twice. */
    fun newHeader(deviceId: String): ByteArray {
        val random = SecureRandom()
        fun bytes(n: Int) = ByteArray(n).also(random::nextBytes)
        val passwordSalt = bytes(SALT)
        val deviceSalt = bytes(SALT)
        return ByteBuffer.allocate(HEADER).put(MAGIC).put(1).put(1).putInt(ROUNDS).put(passwordSalt).put(deviceSalt)
            .put(deviceCheck(deviceId, deviceSalt, ROUNDS)).put(bytes(PREFIX)).putInt(PIECE).array()
    }

    /** What is checked before the rest of the file is even read. */
    fun checkStart(header: ByteArray, length: Int) {
        if (length < MAGIC.size || !header.copyOf(MAGIC.size).contentEquals(MAGIC)) fail(BackupError.NOT_A_BACKUP)
        if (length < HEADER) fail(BackupError.DAMAGED)
        if (header[8] != 1.toByte() || header[9] != 1.toByte()) fail(BackupError.NEWER_VERSION)
    }

    /** The other fields, after the SHA-256. The limit on rounds also keeps a made-up file from blocking the phone. */
    fun checkFields(header: ByteArray) {
        val numbers = ByteBuffer.wrap(header)
        val right = numbers.getInt(ROUNDS_AT) in ROUNDS..2_000_000 && numbers.getInt(PIECE_AT) == PIECE &&
            (RESERVED_AT until HEADER).all { header[it] == 0.toByte() }
        if (!right) fail(BackupError.DAMAGED)
    }

    fun isFromThisPhone(header: ByteArray, deviceId: String): Boolean =
        deviceCheck(deviceId, header.copyOfRange(DEVICE_SALT_AT, DEVICE_CHECK_AT), ByteBuffer.wrap(header).getInt(ROUNDS_AT))
            .contentEquals(header.copyOfRange(DEVICE_CHECK_AT, PREFIX_AT))

    private fun deviceCheck(deviceId: String, salt: ByteArray, rounds: Int) =
        pbkdf2(deviceId.toCharArray(), salt, rounds).copyOf(DEVICE_CHECK)

    /** Slow on purpose. [password] is not changed. */
    fun fileKey(password: CharArray, header: ByteArray, deviceId: String): ByteArray {
        // Plain ASCII is its own NFKC form. Anything else has to pass through a String, which cannot be wiped.
        val normal =
            if (password.all { it.code < 128 }) password.copyOf()
            else Normalizer.normalize(CharBuffer.wrap(password), Normalizer.Form.NFKC).toCharArray()
        val salt = header.copyOfRange(PASSWORD_SALT_AT, DEVICE_SALT_AT)
        var passwordKey: ByteArray? = null
        try {
            passwordKey = pbkdf2(normal, salt, ByteBuffer.wrap(header).getInt(ROUNDS_AT))
            val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(passwordKey, "HmacSHA256")) }
            mac.update("stashista-backup-v1".toByteArray(Charsets.US_ASCII))
            return mac.doFinal(MessageDigest.getInstance("SHA-256").digest(deviceId.toByteArray(Charsets.US_ASCII)))
        } finally {
            normal.fill('\u0000')
            passwordKey?.fill(0)
        }
    }

    private fun pbkdf2(secret: CharArray, salt: ByteArray, rounds: Int): ByteArray {
        val spec = PBEKeySpec(secret, salt, rounds, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** The piece number and the last mark are in the nonce, so pieces cannot be swapped, dropped or cut off. */
    fun Cipher.start(mode: Int, key: ByteArray, header: ByteArray, piece: Int, last: Boolean) {
        val nonce = ByteBuffer.allocate(12).put(header, PREFIX_AT, PREFIX).putInt(piece).put(if (last) 1 else 0).array()
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG * 8, nonce))
        updateAAD(header)
    }
}

/**
 * Encrypts what is written. [open] is called when the first piece is ready, so an error before that leaves the chosen file alone.
 * Only [finish] makes a whole file; [close] alone leaves one that no reader accepts.
 */
internal class PieceWriter(private val header: ByteArray, private val key: ByteArray, private val open: () -> OutputStream) : OutputStream() {
    private val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    private val digest = MessageDigest.getInstance("SHA-256")
    private val plain = ByteArray(BackupLayout.PIECE)
    private var used = 0
    private var piece = 0
    private var size = 0L
    private var out: OutputStream? = null

    override fun write(b: Int) = write(byteArrayOf(b.toByte()))

    override fun write(b: ByteArray, off: Int, len: Int) {
        var from = off
        while (from < off + len) {
            if (used == plain.size) send(last = false)
            val n = minOf(plain.size - used, off + len - from)
            b.copyInto(plain, used, from, from + n)
            used += n
            from += n
        }
    }

    fun finish() {
        send(last = true)
        out?.apply { write(digest.digest()); flush() }
    }

    private fun send(last: Boolean) {
        val to = out ?: open().also { out = it; put(it, header) }
        with(BackupLayout) { cipher.start(Cipher.ENCRYPT_MODE, key, header, piece++, last) }
        put(to, cipher.doFinal(plain, 0, used))
        used = 0
    }

    private fun put(to: OutputStream, bytes: ByteArray) {
        size += bytes.size
        if (size > BackupLayout.MAX_FILE - BackupLayout.DIGEST) BackupLayout.fail(BackupError.TOO_LARGE)
        digest.update(bytes)
        to.write(bytes)
    }

    override fun close() {
        plain.fill(0)
        out?.close()
    }
}

/** Decrypts [file], whose start and SHA-256 were checked. Gives no byte of a piece before the whole piece passed its check. */
internal class PieceReader(file: File, private val header: ByteArray, private val key: ByteArray) : InputStream() {
    private val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    private val input = DataInputStream(file.inputStream())
    private val sealed = ByteArray(BackupLayout.PIECE + BackupLayout.TAG)
    private val plain = ByteArray(sealed.size)
    private var left = file.length() - BackupLayout.HEADER - BackupLayout.DIGEST
    private var piece = 0
    private var from = 0
    private var to = 0

    override fun read(): Int = if (fill()) plain[from++].toInt() and 0xFF else -1

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (!fill()) return -1
        val n = minOf(len, to - from)
        plain.copyInto(b, off, from, from + n)
        from += n
        return n
    }

    private fun fill(): Boolean {
        while (from == to) {
            if (piece > 0 && left == 0L) return false
            if (piece == 0) input.readFully(ByteArray(BackupLayout.HEADER))
            val size = minOf(left, sealed.size.toLong()).toInt()
            left -= size
            input.readFully(sealed, 0, size)
            try {
                with(BackupLayout) { cipher.start(Cipher.DECRYPT_MODE, key, header, piece, last = left == 0L) }
                to = cipher.doFinal(sealed, 0, size, plain, 0)
                from = 0
            } catch (e: GeneralSecurityException) {
                BackupLayout.fail(if (piece == 0) BackupError.WRONG_PASSWORD else BackupError.DAMAGED)
            }
            piece++
        }
        return true
    }

    override fun close() {
        plain.fill(0)
        input.close()
    }
}
