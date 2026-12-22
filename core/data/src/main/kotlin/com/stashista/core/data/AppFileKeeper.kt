package com.stashista.core.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.StrictMode
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.stashista.core.model.Failure
import com.stashista.core.model.FileKeeper
import com.stashista.core.model.KeptFile
import com.stashista.core.model.KeptFileRef
import com.stashista.core.model.Outcome
import com.stashista.core.model.TextSafety
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom

/** Its own class, so that another FileProvider in the app does not replace it when manifests are merged. */
class KeptFileProvider : FileProvider()

/**
 * Copies in `filesDir/saved_files/<random id>/<file name>`: the name and, from its ending, the type need no database column.
 * A source is untrusted: only content:// of another app, and its size is counted, never believed.
 */
class AppFileKeeper(context: Context) : FileKeeper {
    private val context = context.applicationContext
    private val resolver: ContentResolver get() = context.contentResolver
    private val dir get() = File(context.filesDir, "saved_files")

    override suspend fun keep(source: String): Outcome<KeptFile> = withContext(Dispatchers.IO) {
        val uri = Uri.parse(source)
        if (!isFromAnotherApp(uri)) return@withContext Outcome.Failed(Failure.UNSUPPORTED)
        val id = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        val folder = File(dir, id)
        var done = false
        try {
            val name = nameOf(uri)
            val input = resolver.openInputStream(uri) ?: return@withContext Outcome.Failed(Failure.NOT_FOUND)
            val sha = MessageDigest.getInstance("SHA-256")
            var size = 0L
            input.use {
                if (!folder.mkdirs()) return@withContext Outcome.Failed(Failure.STORAGE)
                FileOutputStream(File(folder, name)).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        size += n
                        if (size > MAX_BYTES) return@withContext Outcome.Failed(Failure.TOO_LARGE)
                        out.write(buffer, 0, n)
                        sha.update(buffer, 0, n)
                    }
                    out.fd.sync() // on disk before the database says so
                }
            }
            done = true
            Outcome.Ok(KeptFile(id, name, mimeOf(name), size, sha.digest().joinToString("") { "%02x".format(it) }))
        } catch (e: FileNotFoundException) {
            Outcome.Failed(Failure.NOT_FOUND)
        } catch (e: IOException) {
            val full = (e.cause as? ErrnoException)?.errno == OsConstants.ENOSPC
            Outcome.Failed(if (full) Failure.STORAGE_FULL else Failure.STORAGE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) { // no read grant (any more), or the other app's provider failed
            Outcome.Failed(Failure.NOT_FOUND)
        } finally {
            if (!done) folder.deleteRecursively()
        }
    }

    override suspend fun delete(id: String) {
        withContext(Dispatchers.IO) { folderOf(id)?.deleteRecursively() }
    }

    /** For a shred: every copy, also one that no row names any more. False = something is left. */
    internal suspend fun deleteAll(): Boolean = withContext(Dispatchers.IO) { !dir.exists() || dir.deleteRecursively() }

    /** Called for a tap on the item, on the main thread: this one quick look at the disk is allowed there. */
    override fun find(id: String): KeptFileRef? {
        val rules = StrictMode.allowThreadDiskReads()
        try {
            val file = folderOf(id)?.listFiles()?.singleOrNull() ?: return null
            return KeptFileRef(file.name, mimeOf(file.name), FileProvider.getUriForFile(context, "${context.packageName}.kept", file).toString())
        } finally {
            StrictMode.setThreadPolicy(rules)
        }
    }

    /** [id] is data from the database, not a path: anything but our own random form is refused. */
    private fun folderOf(id: String): File? = if (ID.matches(id)) File(dir, id) else null

    /** Refuses our own providers, so nobody can make the app copy one of its private files. */
    private fun isFromAnotherApp(uri: Uri): Boolean {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false
        val authority = uri.authority?.substringAfterLast('@')?.takeIf { it.isNotEmpty() } ?: return false // "0@authority" names a user
        val own = context.packageName
        return authority != own && !authority.startsWith("$own.") &&
            context.packageManager.resolveContentProvider(authority, 0)?.packageName != own
    }

    /** A clean name with an ending. At most 50 letters, so that it fits a file system limit of 255 bytes in any script. */
    private fun nameOf(uri: Uri): String {
        val given = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: RuntimeException) { // another app's code: a missing name is no reason to refuse the file
            null
        }
        val clean = TextSafety.clean(given, 300).replace(NOT_IN_A_NAME, "_").trimStart('.')
        val ending = clean.substringAfterLast('.', "").takeIf(ENDING::matches)
        val base = (if (ending == null) clean else clean.dropLast(ending.length + 1)).ifBlank { "file" }
        val type = ending ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(typeOf(uri))
        return TextSafety.clean(base, 50) + if (type == null) "" else ".$type"
    }

    private fun typeOf(uri: Uri): String? = try {
        resolver.getType(uri)
    } catch (e: RuntimeException) {
        null
    }

    private fun mimeOf(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

    private companion object {
        const val MAX_BYTES = 25L * 1024 * 1024
        val ID = Regex("[0-9a-f]{32}")
        val ENDING = Regex("[A-Za-z0-9]{1,10}")
        val NOT_IN_A_NAME = Regex("""[/\\:*?"<>|]""")
    }
}
