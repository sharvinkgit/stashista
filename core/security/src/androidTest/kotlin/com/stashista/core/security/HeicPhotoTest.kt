package com.stashista.core.security

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.stashista.core.model.Outcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** HEIC is decoded by Android's video decoder, which the PC does not have. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 28)
class HeicPhotoTest {

    /** `gps_turned.heic` was made with pillow-heif: four colours, orientation 6, a camera name, GPS and XMP. */
    @Test
    fun aTurnedHeicComesOutUprightWithoutItsMetadata() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val original = instrumentation.context.assets.open("gps_turned.heic").use { it.readBytes() }
        assertTrue(original.has("MARKER-CAMERA") && original.has("MARKER-XMP"))
        val source = File(context.cacheDir, "in.heic").apply { writeBytes(original) }
        val photos = File(context.filesDir, "heic_test")
        try {
            val name = (runBlocking { AndroidPhotoSanitizer(context, { photos }).clean(source.path) } as Outcome.Ok).value
            val jpeg = File(photos, name).readBytes()
            assertOnlyAPicture(jpeg)
            assertEquals("BRYG", corners(jpeg))
        } finally {
            source.delete()
            photos.deleteRecursively()
        }
    }
}
