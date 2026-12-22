package com.stashista.core.security

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.stashista.core.model.Failure
import com.stashista.core.model.Outcome
import com.stashista.core.model.PhotoSanitizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/**
 * Turns an untrusted photo into a new 512 x 512 JPEG in [photosDir] (SECURITY_PLAN 10).
 *
 * Only pixels cross over: they are drawn into a new bitmap, so EXIF, GPS, XMP, thumbnails and anything hidden behind
 * the picture stay behind. Bytes, pixels and shape are limited before the picture is decoded.
 *
 * Use one instance: photos are decoded one at a time, so several at once cannot add up in memory.
 */
class AndroidPhotoSanitizer(
    context: Context,
    private val photosDir: () -> File, // a function: asking Android for the folder touches the disk
    private val clock: () -> Long = System::currentTimeMillis,
) : PhotoSanitizer {
    private val appContext = context.applicationContext
    private val decoding = Mutex()

    private class Refused(val reason: Failure) : Exception()

    override suspend fun clean(source: String): Outcome<String> = withContext(Dispatchers.IO) {
        var copy: File? = null
        try {
            val file = open(source).use { input ->
                val work = File(appContext.cacheDir, "photo_clean").apply { mkdirs() }
                deleteLeftovers(work)
                File.createTempFile("photo", ".raw", work).also { copy = it; copyLimited(input, it) }
            }
            decoding.withLock { Outcome.Ok(save(encode(square(file)))) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Refused) {
            Outcome.Failed(e.reason)
        } catch (e: OutOfMemoryError) {
            Outcome.Failed(Failure.TOO_LARGE)
        } catch (e: Exception) { // the disk, or whatever the app behind a content address throws
            Outcome.Failed(Failure.STORAGE)
        } finally {
            copy?.delete()
        }
    }

    /**
     * A `content://` address of another app, or a file in our own cache. Never another path (it could name the database),
     * and never our own provider: an app posing as a gallery could name a private file that only we may open (threat T5).
     */
    private fun open(source: String): InputStream {
        if (source.startsWith("content://")) {
            val uri = Uri.parse(source)
            val owner = uri.authority.orEmpty().substringAfterLast('@') // "0@com.example" names the phone user too
            if (owner.isEmpty() || owner.startsWith(appContext.packageName)) throw Refused(Failure.INVALID_LINK)
            return appContext.contentResolver.openInputStream(uri) ?: throw Refused(Failure.STORAGE)
        }
        val file = try {
            File(source).takeIf { it.isAbsolute }?.canonicalFile // follows links and `..`
        } catch (e: IOException) {
            null
        }
        if (file == null || !file.startsWith(appContext.cacheDir.canonicalFile)) throw Refused(Failure.INVALID_LINK)
        return file.inputStream()
    }

    private suspend fun copyLimited(input: InputStream, to: File) = to.outputStream().use { out ->
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > PhotoLimits.MAX_BYTES) throw Refused(Failure.TOO_LARGE)
            out.write(buffer, 0, n)
        }
    }

    /** Copies left by a crash still hold the original photo with its place, so they must not stay. */
    private fun deleteLeftovers(work: File) {
        val old = clock() - LEFTOVER_AGE_MS
        val files = work.listFiles().orEmpty().toList() +
            photosDir().listFiles { f -> f.name.endsWith(".jpg.tmp") }.orEmpty()
        files.filter { it.lastModified() < old }.forEach { it.delete() }
    }

    private fun square(file: File): Bitmap {
        val head = ByteArray(PhotoType.HEAD_BYTES)
        val read = file.inputStream().use { it.read(head) }
        val type = PhotoType.of(head.copyOf(read.coerceAtLeast(0)), Build.VERSION.SDK_INT) ?: throw Refused(Failure.UNSUPPORTED)

        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode(file, options)
        val (width, height) = options.outWidth to options.outHeight
        // The decoder must agree with the first bytes, else it is a format we did not allow (AVIF inside `mif1`).
        if (width <= 0 || height <= 0 || options.outMimeType != type.mime) throw Refused(Failure.UNSUPPORTED)
        if (!PhotoLimits.allows(width, height)) throw Refused(Failure.TOO_LARGE)

        options.apply {
            inJustDecodeBounds = false
            inSampleSize = PhotoLimits.sampleSize(width, height)
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        }
        val decoded = decode(file, options) ?: throw Refused(Failure.UNSUPPORTED)
        try {
            val matrix = Matrix().apply {
                setTranslate(-decoded.width / 2f, -decoded.height / 2f)
                postConcat(upright(file))
                val scale = PhotoLimits.SIDE.toFloat() / minOf(decoded.width, decoded.height)
                postScale(scale, scale)
                postTranslate(PhotoLimits.SIDE / 2f, PhotoLimits.SIDE / 2f)
            }
            // createBitmap(source, ...) would also carry over an HDR gain map; a new bitmap has pixels only.
            return Bitmap.createBitmap(PhotoLimits.SIDE, PhotoLimits.SIDE, Bitmap.Config.ARGB_8888).also {
                Canvas(it).apply {
                    drawColor(Color.WHITE) // JPEG has no transparency
                    drawBitmap(decoded, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
                }
            }
        } finally {
            decoded.recycle()
        }
    }

    private fun decode(file: File, options: BitmapFactory.Options): Bitmap? =
        file.inputStream().use { BitmapFactory.decodeStream(it, null, options) }

    /** The turn and flip that make the photo upright. Damaged EXIF counts as "already upright". */
    @SuppressLint("ExifInterface") // the platform class is enough for one tag; no new library
    private fun upright(file: File): Matrix {
        val orientation = try {
            file.inputStream().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0) }
        } catch (e: Exception) {
            0
        }
        return Matrix().apply {
            when (orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
            }
        }
    }

    /** Pure noise is about 200 KB, so a real photo never meets the cap. */
    private fun encode(bitmap: Bitmap): ByteArray = try {
        val out = ByteArrayOutputStream()
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)) throw Refused(Failure.STORAGE)
        if (out.size() > PhotoLimits.MAX_OUTPUT_BYTES) throw Refused(Failure.TOO_LARGE)
        out.toByteArray()
    } finally {
        bitmap.recycle()
    }

    private fun save(jpeg: ByteArray): String {
        val dir = photosDir().apply { mkdirs() }
        val name = "${UUID.randomUUID()}.jpg"
        val part = File(dir, "$name.tmp")
        try {
            part.writeBytes(jpeg)
            if (!part.renameTo(File(dir, name))) throw Refused(Failure.STORAGE)
        } finally {
            part.delete() // does nothing after the rename
        }
        return name
    }

    private companion object {
        const val LEFTOVER_AGE_MS = 60 * 60 * 1000L
    }
}
