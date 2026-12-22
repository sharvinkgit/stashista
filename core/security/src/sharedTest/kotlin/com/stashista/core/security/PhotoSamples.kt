package com.stashista.core.security

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater

/** Hostile and awkward photos, built here byte by byte so that a reader can see what is in them. */
internal object PhotoSamples {
    /** Marks everything that must not survive. */
    const val MARKER = "MARKER-"
    const val XMP_NAMESPACE = "http://ns.adobe.com/xap/1.0/"

    /** Red top left, green top right, blue bottom left, yellow bottom right. */
    fun fourColours(width: Int = 1200, height: Int = 800): Bitmap = picture(width, height) { canvas, paint ->
        val (x, y) = width / 2f to height / 2f
        canvas.drawRect(0f, 0f, x, y, paint.apply { color = Color.RED })
        canvas.drawRect(x, 0f, width.toFloat(), y, paint.apply { color = Color.GREEN })
        canvas.drawRect(0f, y, x, height.toFloat(), paint.apply { color = Color.BLUE })
        canvas.drawRect(x, y, width.toFloat(), height.toFloat(), paint.apply { color = Color.YELLOW })
    }

    fun picture(width: Int, height: Int, draw: (Canvas, Paint) -> Unit): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it), Paint()) }

    fun Bitmap.bytes(format: Bitmap.CompressFormat, quality: Int = 95): ByteArray =
        ByteArrayOutputStream().also { check(compress(format, quality, it)) }.toByteArray()

    /** Like a phone's motion photo: camera, GPS and turn in EXIF, a thumbnail, XMP, IPTC, a comment, a video at the end. */
    fun phoneJpeg(orientation: Int, picture: Bitmap = fourColours()): ByteArray {
        val jpeg = picture.bytes(Bitmap.CompressFormat.JPEG)
        val thumbnail = fourColours(160, 120).bytes(Bitmap.CompressFormat.JPEG) + ascii("${MARKER}THUMB")
        return jpeg.copyOf(2) +
            segment(0xE1, ascii("Exif\u0000\u0000") + exif(orientation, thumbnail)) +
            segment(0xE1, ascii("$XMP_NAMESPACE\u0000<x:xmpmeta>${MARKER}XMP</x:xmpmeta>")) +
            segment(0xED, ascii("Photoshop 3.0\u0000${MARKER}IPTC")) +
            segment(0xFE, ascii("${MARKER}COMMENT")) +
            jpeg.copyOfRange(2, jpeg.size) +
            ascii("${MARKER}MOTION".repeat(15_000))
    }

    /** A TIFF block: camera name and orientation, GPS 12.9716 N 77.5946 E, and a thumbnail. */
    fun exif(orientation: Int, thumbnail: ByteArray): ByteArray {
        val make = ascii("${MARKER}CAMERA\u0000")
        val ifd0 = 8
        val gps = ifd0 + 2 + 3 * 12 + 4
        val ifd1 = gps + 2 + 4 * 12 + 4
        val makeAt = ifd1 + 2 + 3 * 12 + 4
        val latAt = makeAt + make.size + make.size % 2
        val lonAt = latAt + 24
        val thumbAt = lonAt + 24
        return ByteBuffer.allocate(thumbAt + thumbnail.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(ascii("II")).putShort(42).putInt(ifd0)
            fun entry(tag: Int, type: Int, count: Int, value: Int) {
                putShort(tag.toShort()).putShort(type.toShort()).putInt(count).putInt(value)
            }
            putShort(3)
            entry(0x010F, 2, make.size, makeAt)
            entry(0x0112, 3, 1, orientation)
            entry(0x8825, 4, 1, gps)
            putInt(ifd1)
            putShort(4)
            entry(1, 2, 2, 'N'.code)
            entry(2, 5, 3, latAt)
            entry(3, 2, 2, 'E'.code)
            entry(4, 5, 3, lonAt)
            putInt(0)
            putShort(3)
            entry(0x0103, 3, 1, 6)
            entry(0x0201, 4, 1, thumbAt)
            entry(0x0202, 4, 1, thumbnail.size)
            putInt(0)
            put(make)
            position(latAt)
            intArrayOf(12, 1, 58, 1, 1776, 100, 77, 1, 35, 1, 4056, 100).forEach { putInt(it) }
            put(thumbnail)
        }.array()
    }

    private fun segment(marker: Int, body: ByteArray): ByteArray =
        byteArrayOf(0xFF.toByte(), marker.toByte(), ((body.size + 2) shr 8).toByte(), (body.size + 2).toByte()) + body

    /** A grey PNG of any size. Without [pixels] its picture block is empty: only the size can be read. */
    fun greyPng(width: Int, height: Int, pixels: Boolean = true): ByteArray {
        val header = ByteBuffer.allocate(13).putInt(width).putInt(height).put(byteArrayOf(8, 0, 0, 0, 0)).array()
        return PNG_MAGIC + pngChunk("IHDR", header) +
            pngChunk("IDAT", if (pixels) deflateZeros((width + 1L) * height) else ByteArray(0)) +
            pngChunk("IEND", ByteArray(0))
    }

    /** [png] with a text and an EXIF block after its header. */
    fun pngWithMetadata(png: ByteArray): ByteArray {
        val afterHeader = PNG_MAGIC.size + 25
        return png.copyOf(afterHeader) +
            pngChunk("tEXt", ascii("Comment\u0000${MARKER}TEXT")) +
            pngChunk("eXIf", exif(1, ascii("${MARKER}THUMB"))) +
            png.copyOfRange(afterHeader, png.size)
    }

    /** [webp] in the extended form with EXIF and XMP blocks. Newer Androids already write that form, older ones do not. */
    fun webpWithMetadata(webp: ByteArray, width: Int, height: Int): ByteArray {
        fun size24(v: Int) = byteArrayOf((v - 1).toByte(), ((v - 1) shr 8).toByte(), ((v - 1) shr 16).toByte())
        val blocks = webp.copyOfRange(12, webp.size)
        val extended = if (String(blocks, 0, 4, Charsets.ISO_8859_1) == "VP8X") blocks else {
            riffChunk("VP8X", ByteArray(4) + size24(width) + size24(height)) + blocks
        }
        extended[8] = (extended[8].toInt() or 0x0C).toByte() // "has EXIF and XMP"
        val body = ascii("WEBP") + extended +
            riffChunk("EXIF", exif(1, ascii("${MARKER}THUMB"))) +
            riffChunk("XMP ", ascii("${MARKER}XMP"))
        return ascii("RIFF") + le(body.size) + body
    }

    fun ascii(text: String) = text.toByteArray(Charsets.ISO_8859_1)

    private val PNG_MAGIC = ascii("\u0089PNG\r\n\u001A\n")

    private fun le(v: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()

    private fun riffChunk(name: String, body: ByteArray) =
        ascii(name) + le(body.size) + body + ByteArray(body.size % 2)

    private fun pngChunk(name: String, body: ByteArray): ByteArray {
        val named = ascii(name) + body
        val crc = CRC32().apply { update(named) }.value.toInt()
        return ByteBuffer.allocate(named.size + 8).putInt(body.size).put(named).putInt(crc).array()
    }

    private fun deflateZeros(count: Long): ByteArray {
        val deflater = Deflater(9)
        val out = ByteArrayOutputStream()
        val zeros = ByteArray(1 shl 16)
        val buffer = ByteArray(1 shl 16)
        var left = count
        while (left > 0) {
            val n = minOf(left, zeros.size.toLong()).toInt()
            deflater.setInput(zeros, 0, n)
            left -= n
            while (!deflater.needsInput()) out.write(buffer, 0, deflater.deflate(buffer))
        }
        deflater.finish()
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
        deflater.end()
        return out.toByteArray()
    }
}
