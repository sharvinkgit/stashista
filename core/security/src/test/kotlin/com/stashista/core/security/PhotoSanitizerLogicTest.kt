package com.stashista.core.security

import android.content.Context
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.stashista.core.model.Failure
import com.stashista.core.model.Outcome
import com.stashista.core.security.PhotoSamples.ascii
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.io.InputStream

/** The rules around decoding: which source, which type, which size, and what is left on disk. */
@RunWith(AndroidJUnit4::class)
class PhotoSanitizerLogicTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val photos = File(context.filesDir, "photos")
    private val work = File(context.cacheDir, "photo_clean")
    private var now = System.currentTimeMillis()
    private val sanitizer = AndroidPhotoSanitizer(context, { photos }, { now })

    private fun clean(source: String) = runBlocking { sanitizer.clean(source) }

    private fun cleanStream(stream: InputStream): Outcome<String> {
        val uri = Uri.parse("content://media/picker/0/1")
        shadowOf(context.contentResolver).registerInputStream(uri, stream)
        return clean(uri.toString())
    }

    @Test
    fun theTypeComesFromTheFirstBytes() {
        fun type(text: String, sdk: Int = 36) = PhotoType.of(ascii(text), sdk)
        assertEquals(PhotoType.JPEG, type("\u00FF\u00D8\u00FF\u00E0"))
        assertEquals(PhotoType.PNG, type("\u0089PNG\r\n\u001A\n\u0000\u0000\u0000\r"))
        assertEquals(PhotoType.WEBP, type("RIFF\u0001\u0002\u0003\u0004WEBP"))
        for (brand in listOf("heic", "heix", "mif1")) {
            assertEquals(PhotoType.HEIC, type("\u0000\u0000\u0000\u0018ftyp$brand", 28))
            assertNull("Android 8 cannot decode it", type("\u0000\u0000\u0000\u0018ftyp$brand", 27))
        }
        for (other in listOf("", "\u00FF\u00D8", "\u0089PNG", "RIFF\u0001\u0002\u0003\u0004WAVE", "RIFFWEBP", "GIF89a......",
            "\u0000\u0000\u0000\u0018ftypavif", "\u0000\u0000\u0000\u0018ftypisom", "\u0000\u0000\u0000\u0018ftyphei", "%PDF-1.7....")) {
            assertNull(other, type(other))
        }
    }

    @Test
    fun sizeRules() {
        assertTrue(PhotoLimits.allows(10_000, 5_000))
        assertFalse(PhotoLimits.allows(50_000_001, 1))
        assertFalse(PhotoLimits.allows(10_000, 5_001))
        assertFalse("no overflow", PhotoLimits.allows(65_536, 65_536))
        assertFalse(PhotoLimits.allows(Int.MAX_VALUE, Int.MAX_VALUE))
        assertTrue(PhotoLimits.allows(5_000, 500))
        assertFalse(PhotoLimits.allows(5_001, 500))
        assertFalse(PhotoLimits.allows(500, 5_001))

        val expected = mapOf(
            (1 to 1) to 1, (512 to 512) to 1, (1023 to 4000) to 1, (1024 to 1024) to 2, (4000 to 3000) to 4, (4096 to 4096) to 8,
            (8160 to 6120) to 8,
        )
        for ((size, sample) in expected) assertEquals("$size", sample, PhotoLimits.sampleSize(size.first, size.second))
    }

    @Test
    fun anEndlessStreamIsStoppedWhileReading() {
        var given = 0L
        val endless = object : InputStream() {
            override fun read(): Int = 0xFF.also { given++ }
            override fun read(b: ByteArray, off: Int, len: Int): Int = len.also { given += it }
        }
        assertEquals(Outcome.Failed(Failure.TOO_LARGE), cleanStream(endless))
        assertTrue("$given", given <= PhotoLimits.MAX_BYTES + 64 * 1024)
        assertEquals(0, work.list().orEmpty().size)
    }

    @Test
    fun onlyContentAddressesAndOurOwnCacheAreRead() {
        val png = PhotoSamples.greyPng(600, 600)
        val outside = File(context.filesDir, "private.png").apply { writeBytes(png) }
        val nextDoor = File(context.cacheDir.path + "_other").apply { mkdirs() }.resolve("a.png").apply { writeBytes(png) }
        val sources = listOf(
            outside.path,
            nextDoor.path, // same start of the name, another folder
            File(context.cacheDir, "../${context.filesDir.name}/private.png").path,
            "file://${outside.path}", "https://example.com/a.png", "android.resource://x/1", "data:image/png;base64,AA",
            "CONTENT://media/1", "a.png", "", "\u0000", "content://", "content:///a",
            "content://${context.packageName}.files/a.png", "content://0@${context.packageName}.files/a.png",
        )
        for (source in sources) assertEquals(source, Outcome.Failed(Failure.INVALID_LINK), clean(source))
    }

    @Test
    fun copiesLeftByACrashAreDeletedAfterAnHour() {
        val old = File(work.apply { mkdirs() }, "photo1.raw").apply { writeText("x") }
        val oldPart = File(photos.apply { mkdirs() }, "a.jpg.tmp").apply { writeText("x") }
        val kept = File(photos, "b.jpg").apply { writeText("x") }
        val source = File(context.cacheDir, "in.png").apply { writeBytes(PhotoSamples.greyPng(600, 600)) }

        assertTrue(clean(source.path) is Outcome.Ok)
        assertTrue("may still be in use", old.exists() && oldPart.exists())
        now += 61 * 60 * 1000
        assertTrue(clean(source.path) is Outcome.Ok)
        assertFalse(old.exists())
        assertFalse(oldPart.exists())
        assertTrue(kept.exists())
    }
}
