package com.stashista.core.security

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.stashista.core.model.Failure
import com.stashista.core.model.Outcome
import com.stashista.core.security.PhotoSamples.ascii
import com.stashista.core.security.PhotoSamples.bytes
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs
import kotlin.random.Random

/** SECURITY_PLAN 10. Runs on the PC (Robolectric with the real drawing code) and on an emulator or phone. */
@RunWith(AndroidJUnit4::class)
class PhotoSanitizerTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val photos = File(context.filesDir, "photos_test")
    private val sources = File(context.cacheDir, "photos_test")
    private val work = File(context.cacheDir, "photo_clean")
    private val sanitizer = AndroidPhotoSanitizer(context, { photos })

    @After
    fun deleteFiles() {
        listOf(photos, sources, work).forEach { it.deleteRecursively() }
    }

    private fun source(bytes: ByteArray, name: String = "in.img"): File =
        File(sources.apply { mkdirs() }, name).apply { writeBytes(bytes) }

    private fun clean(bytes: ByteArray): Outcome<String> {
        val outcome = runBlocking { sanitizer.clean(source(bytes).path) }
        assertEquals("the copy of the original is deleted", emptyList<File>(), work.listFiles().orEmpty().toList())
        assertFalse(photos.listFiles().orEmpty().any { it.name.endsWith(".tmp") })
        return outcome
    }

    private fun cleaned(bytes: ByteArray): ByteArray {
        val name = (clean(bytes) as Outcome.Ok).value
        assertTrue(name, Regex("[0-9a-f-]{36}\\.jpg").matches(name))
        return File(photos, name).readBytes()
    }

    private fun assertRefused(reason: Failure, bytes: ByteArray) {
        assertEquals(Outcome.Failed(reason), clean(bytes))
        assertEquals("nothing is stored", 0, photos.listFiles().orEmpty().size)
    }

    @Test
    fun placeCameraThumbnailAndVideoAreGone() {
        val original = PhotoSamples.phoneJpeg(orientation = 6)
        // First prove that the sample really gives the place away, else this test would prove nothing.
        val exif = original.inputStream().use { ExifInterface(it) }
        val place = FloatArray(2)
        assertTrue(exif.getLatLong(place))
        assertEquals(12.9716f, place[0], 0.0001f)
        assertEquals(77.5946f, place[1], 0.0001f)
        assertNotNull(exif.thumbnail)
        for (part in listOf("CAMERA", "THUMB", "XMP", "IPTC", "COMMENT", "MOTION")) {
            assertTrue(part, original.has(PhotoSamples.MARKER + part))
        }

        val jpeg = cleaned(original)
        assertOnlyAPicture(jpeg)
        val after = jpeg.inputStream().use { ExifInterface(it) }
        assertFalse(after.getLatLong(place))
        assertEquals(null, after.thumbnail)
    }

    @Test
    fun everyOrientationComesOutUpright() {
        // Top left, top right, bottom left, bottom right, by the meaning of the 8 values in the EXIF standard.
        val expected = mapOf(
            0 to "RGBY", 1 to "RGBY", 2 to "GRYB", 3 to "YBGR", 4 to "BYRG", 5 to "RBGY", 6 to "BRYG", 7 to "YGBR", 8 to "GYRB",
            99 to "RGBY",
        )
        for ((orientation, corners) in expected) {
            assertEquals("orientation $orientation", corners, corners(cleaned(PhotoSamples.phoneJpeg(orientation))))
        }
    }

    @Test
    fun pngAndWebpAreAcceptedWithoutTheirMetadata() {
        val picture = PhotoSamples.fourColours()
        val png = PhotoSamples.pngWithMetadata(picture.bytes(Bitmap.CompressFormat.PNG))
        @Suppress("DEPRECATION") // its replacements need Android 11
        val webp = PhotoSamples.webpWithMetadata(picture.bytes(Bitmap.CompressFormat.WEBP), 1200, 800)
        for (original in listOf(png, webp)) {
            assertTrue(original.has(PhotoSamples.MARKER))
            val jpeg = cleaned(original)
            assertOnlyAPicture(jpeg)
            assertEquals("RGBY", corners(jpeg))
        }
    }

    @Test
    fun tooManyBytesPixelsOrAStripAreRefused() {
        val jpeg = PhotoSamples.phoneJpeg(1)
        assertRefused(Failure.TOO_LARGE, jpeg.copyOf(20 * 1024 * 1024 + 1))
        // Without pixels: only an answer from the size alone can be TOO_LARGE.
        assertRefused(Failure.TOO_LARGE, PhotoSamples.greyPng(10_000, 5_001, pixels = false))
        assertRefused(Failure.TOO_LARGE, PhotoSamples.greyPng(1, 60_000))
        assertRefused(Failure.TOO_LARGE, PhotoSamples.greyPng(512, 97_000))
        assertOnlyAPicture(cleaned(PhotoSamples.greyPng(10_000, 5_000))) // the most that is allowed
    }

    @Test
    fun otherTypesAndGarbageAreRefused() {
        val gif = ascii("GIF89a") + byteArrayOf(1, 0, 1, 0, 0, 0, 0, 0x2C, 0, 0, 0, 0, 1, 0, 1, 0, 0, 2, 2, 0x44, 1, 0, 0x3B)
        val bmp = ascii("BM") + ByteArray(200)
        val svg = ascii("<svg xmlns='http://www.w3.org/2000/svg'/>")
        val noise = Random(4).nextBytes(5_000)
        val jpegMagicOnly = byteArrayOf(-1, -40, -1) + noise
        val avifInMif1 = ascii("\u0000\u0000\u0000\u0018ftypmif1\u0000\u0000\u0000\u0000avifmif1") + noise
        for (bytes in listOf(ByteArray(0), byteArrayOf(-1), gif, bmp, svg, noise, jpegMagicOnly, avifInMif1)) {
            assertRefused(Failure.UNSUPPORTED, bytes)
        }
    }

    /** A cut or changed photo may still show something. Whatever comes out must be clean, and nothing may crash. */
    @Test
    fun damagedPhotosAreRefusedOrComeOutClean() {
        val picture = PhotoSamples.fourColours(700, 600)
        val jpeg = PhotoSamples.phoneJpeg(6, picture)
        val png = PhotoSamples.pngWithMetadata(picture.bytes(Bitmap.CompressFormat.PNG))
        val random = Random(7)
        for (whole in listOf(jpeg, png)) {
            photos.deleteRecursively()
            assertRefused(Failure.UNSUPPORTED, whole.copyOf(20))
            val cut = listOf(40, 300, 3_000, whole.size / 3, whole.size / 2).map { whole.copyOf(it) }
            val flipped = List(60) {
                whole.copyOf().also { b -> repeat(8) { b[random.nextInt(3, minOf(b.size, 9_000))] = random.nextInt().toByte() } }
            }
            for (bytes in cut + flipped) {
                when (val outcome = clean(bytes)) {
                    is Outcome.Ok -> assertOnlyAPicture(File(photos, outcome.value).readBytes())
                    is Outcome.Failed -> assertTrue(outcome.reason in setOf(Failure.UNSUPPORTED, Failure.TOO_LARGE))
                }
            }
        }
    }

    @Test
    fun noiseStaysUnderTheSizeThatCanBeShared() {
        val random = Random(1)
        val pixels = IntArray(512 * 512) { random.nextInt() or (0xFF shl 24) }
        val noise = Bitmap.createBitmap(pixels, 512, 512, Bitmap.Config.ARGB_8888)
        assertOnlyAPicture(cleaned(noise.bytes(Bitmap.CompressFormat.PNG)))
    }
}

internal fun ByteArray.has(text: String) = String(this, Charsets.ISO_8859_1).contains(text)

/** Walks the JPEG block by block, so that any leftover block or byte is found, not only the known ones. */
internal fun assertOnlyAPicture(jpeg: ByteArray) {
    fun at(i: Int) = jpeg[i].toInt() and 0xFF
    assertEquals(listOf(0xFF, 0xD8), listOf(at(0), at(1)))
    var i = 2
    while (at(i + 1) != 0xDA) {
        assertEquals(0xFF, at(i))
        val length = (at(i + 2) shl 8) or at(i + 3)
        val body = jpeg.copyOfRange(i + 4, i + 2 + length)
        when (at(i + 1)) {
            0xE0 -> assertTrue(body.has("JFIF"))
            0xE2 -> assertTrue("only a colour profile", body.has("ICC_PROFILE"))
            0xC0, 0xC2, 0xC4, 0xDB, 0xDD -> Unit // the picture itself
            else -> throw AssertionError("unexpected block ${at(i + 1).toString(16)}")
        }
        i += 2 + length
    }
    // The first end mark inside the picture data is also the end of the file.
    var end = i + 2
    while (!(at(end) == 0xFF && at(end + 1) == 0xD9)) end++
    assertEquals("no bytes after the end", jpeg.size, end + 2)

    for (left in listOf("Exif", "GPS", PhotoSamples.XMP_NAMESPACE, "http://ns.adobe.com", "Photoshop", PhotoSamples.MARKER)) {
        assertFalse(left, jpeg.has(left))
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
    assertEquals(512 to 512, bounds.outWidth to bounds.outHeight)
    assertTrue(jpeg.size <= 300_000)
}

internal fun corners(jpeg: ByteArray): String {
    val bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
    return listOf(20 to 20, 491 to 20, 20 to 491, 491 to 491).joinToString("") { (x, y) -> letter(bitmap.getPixel(x, y)) }
}

private fun letter(pixel: Int): String {
    val names = mapOf("R" to Color.RED, "G" to Color.GREEN, "B" to Color.BLUE, "Y" to Color.YELLOW)
    return names.entries.firstOrNull { (_, c) ->
        abs(Color.red(c) - Color.red(pixel)) < 40 && abs(Color.green(c) - Color.green(pixel)) < 40 &&
            abs(Color.blue(c) - Color.blue(pixel)) < 40
    }?.key ?: "?"
}
