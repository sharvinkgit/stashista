package com.stashista.core.share

import com.stashista.core.model.ImportError
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LinkPayloadInflateCapTest {

    private class CountingInflater : Inflater() {
        var written = 0L
        var ended = false
        override fun inflate(output: ByteArray, off: Int, len: Int): Int = super.inflate(output, off, len).also { written += it }
        override fun end() {
            ended = true
            super.end()
        }
    }

    private fun bomb(size: Int): ByteArray = ByteArrayOutputStream().also { out ->
        DeflaterOutputStream(out, Deflater(9)).use { it.write(ByteArray(size)) }
    }.toByteArray()

    /**
     * zlib packs at most about 1,030 to 1, so 1,500 characters can hold about 1.1 MB. The edge itself (8,192 bytes read,
     * 8,193 refused) is in `payload-golden.json`.
     */
    @Test
    fun aBombStopsAtTheCap() {
        val biggestInALink = bomb(1_100_000)
        assertTrue(wrap(biggestInALink).length in 1_400..1_500)
        assertEquals(failed(ImportError.DAMAGED), DefaultLinkPayloadCodec().decode(wrap(biggestInALink)))
        for (zlib in listOf(biggestInALink, bomb(10_000_000))) {
            val inflater = CountingInflater()
            assertNull(inflateCapped(zlib, 8_192, inflater))
            assertTrue("unpacked ${inflater.written} bytes", inflater.written <= 8_193)
            assertTrue("native memory was not freed", inflater.ended)
        }
    }
}
