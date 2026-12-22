package com.stashista.core.share

import com.stashista.core.model.ImportError
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipException

/** A limit was passed while reading. */
internal class GuardTripped(val error: ImportError) : RuntimeException()

/**
 * Stops hostile JSON before the JSON reader keeps it in memory: too many bytes in total, a too long string, name or number,
 * or too deep nesting. [alive] is called for every block and may throw, so a long file can be cancelled.
 */
internal class JsonGuardInputStream(
    private val inner: InputStream,
    private val maxBytes: Long = StashistaFormat.MAX_EXPANDED,
    private val maxString: Int = StashistaFormat.MAX_STRING,
    private val maxDepth: Int = StashistaFormat.MAX_DEPTH,
    private val alive: () -> Unit = {},
) : InputStream() {
    private var total = 0L
    private var run = 0 // bytes of the string or number so far
    private var depth = 0
    private var inString = false
    private var escaped = false

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        alive()
        val n = try {
            inner.read(b, off, len)
        } catch (e: EOFException) { // JsonReader takes this one for a proper end
            throw ZipException("cut off")
        }
        for (i in off until off + n) step((b[i].toInt() and 0xFF).toChar())
        total += n.coerceAtLeast(0)
        if (total > maxBytes) throw GuardTripped(ImportError.TOO_LARGE)
        return n
    }

    private fun step(c: Char) {
        when {
            escaped -> { escaped = false; run++ }
            inString && c == '\\' -> { escaped = true; run++ }
            c == '"' -> { inString = !inString; run = 0 }
            inString -> run++
            c == '{' || c == '[' -> { run = 0; if (++depth > maxDepth) throw GuardTripped(ImportError.DAMAGED) }
            c == '}' || c == ']' -> { run = 0; depth-- }
            c <= ' ' || c == ',' || c == ':' -> run = 0
            else -> run++
        }
        if (run > maxString) throw GuardTripped(ImportError.TOO_LARGE)
    }

    override fun close() = inner.close()
}

/**
 * One gzip member as `GZIPOutputStream` writes it, and nothing after it. `GZIPInputStream` is not used for a stranger's file: it
 * goes on into further members by calling itself, so a file of a million empty ones overflows the stack.
 */
internal class SingleGzipInputStream(input: InputStream) : InflaterInputStream(input.afterGzipHeader(), Inflater(true), 64 * 1024) {
    private val crc = CRC32()
    private var ended = false

    override fun read(b: ByteArray, off: Int, size: Int): Int {
        if (ended) return -1
        val n = super.read(b, off, size)
        if (n > 0) crc.update(b, off, n)
        if (n < 0) {
            checkEnd()
            ended = true
        }
        return n
    }

    private fun checkEnd() {
        val unread = inf.remaining
        val rest = DataInputStream(SequenceInputStream(ByteArrayInputStream(buf, len - unread, unread), `in`))
        val sum = Integer.reverseBytes(rest.readInt())
        val length = Integer.reverseBytes(rest.readInt())
        if (sum != crc.value.toInt() || length != inf.bytesWritten.toInt() || rest.read() != -1) throw ZipException("bad end")
    }

    override fun close() {
        super.close()
        inf.end()
    }
}

private fun InputStream.afterGzipHeader(): InputStream = apply {
    val head = ByteArray(10)
    DataInputStream(this).readFully(head)
    // 1F 8B, deflate, no flags; time, level and system may be anything
    if (head[0] != 0x1F.toByte() || head[1] != 0x8B.toByte() || head[2] != 8.toByte() || head[3] != 0.toByte()) throw ZipException("not gzip")
}
