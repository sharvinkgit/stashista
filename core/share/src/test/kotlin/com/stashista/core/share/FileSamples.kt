package com.stashista.core.share

import android.graphics.Bitmap
import com.stashista.core.model.Decoded
import com.stashista.core.model.ImportError
import com.stashista.core.model.SharedLink
import com.stashista.core.model.SharedProfile
import com.stashista.core.model.StagedImport
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.runBlocking

/** Builds and opens `.stashista` files without the writer, the way a stranger would. */
internal val HEADER = byteArrayOf(0x89.toByte(), 0x53, 0x54, 0x53, 0x48, 0x0D, 0x0A, 0x1A, 0, 1, 0, 0)

internal fun gzip(write: (GZIPOutputStream) -> Unit): ByteArray =
    ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use(write) }.toByteArray()

internal fun fileOf(json: String): ByteArray = HEADER + gzip { it.write(json.toByteArray()) }

internal fun jsonIn(file: ByteArray): String = GZIPInputStream(file.inputStream(12, file.size - 12)).readBytes().decodeToString()

/** A whole file around the given folders and links. */
internal fun json(folders: String = "", links: String = "", more: String = "") =
    """{"kind":"profile","id":"${"ab".repeat(16)}","owner":"asha","name":"Skincare","date":"2026-12-15"$more,"folders":[$folders],"links":[$links]}"""

internal const val GOOD_LINK = """{"u":"https://a.example/1","k":"w"}"""

internal fun profile(photo: ByteArray? = null) =
    SharedProfile(library = false, id = "ab".repeat(16), owner = "asha", name = "Skincare", about = "About it", date = "2026-12-15", photoJpeg = photo)

internal fun written(profile: SharedProfile, folders: List<String>, links: List<SharedLink>): ByteArray {
    val out = ByteArrayOutputStream()
    runBlocking { DefaultStashistaFileWriter().write(profile, folders, links.asFlow(), out) }
    return out.toByteArray()
}

internal fun jpeg(side: Int): ByteArray = ByteArrayOutputStream().also {
    Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 85, it)
}.toByteArray()

/** Reads files into a folder of its own. After a failure nothing may be left there. */
internal class ReadBench {
    val dir: File = Files.createTempDirectory("staging").toFile().apply { deleteOnExit() }
    private val reader = DefaultStashistaFileReader { dir }

    fun read(file: ByteArray): Decoded<StagedImport> = runBlocking { reader.read(file.inputStream()) }.also {
        if (it is Decoded.Failed) check(dir.list()!!.isEmpty()) { "left behind: ${dir.list()!!.toList()}" }
    }

    /** Null = accepted. */
    fun error(file: ByteArray): ImportError? = when (val result = read(file)) {
        is Decoded.Failed -> result.error
        is Decoded.Ok -> runBlocking { result.value.discard() }.let { null }
    }

    fun ok(file: ByteArray): StagedImport = (read(file) as Decoded.Ok).value
}
