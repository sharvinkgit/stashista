package com.stashista.core.share

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.stashista.core.model.Decoded
import com.stashista.core.model.ImportError
import com.stashista.core.model.ImportInbox
import com.stashista.core.model.StagedImport
import com.stashista.core.model.StashistaFileReader
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Opens received files. Nothing is fetched and nothing reaches the library here. [stagingDir] must be a folder of its own in the
 * cache: everything in it is deleted on first use. Use one instance per process.
 */
class DefaultImportInbox(
    context: Context,
    private val reader: StashistaFileReader,
    private val stagingDir: () -> File, // a function: asking Android for the folder touches the disk
    private val clock: () -> Long = System::currentTimeMillis,
) : ImportInbox {
    private val app = context.applicationContext

    private class Opened(val staged: StagedImport, val at: Long)

    private val opened = LinkedHashMap<String, Opened>() // oldest first
    private val cleaning = Mutex()
    private var cleaned = false

    override suspend fun open(source: String): Decoded<StagedImport> = withContext(Dispatchers.IO) {
        val uri = Uri.parse(source)
        if (!isFromAnotherApp(uri)) return@withContext Decoded.Failed(ImportError.NOT_OURS)
        deleteLeftovers()
        val copy = File(stagingDir(), "${UUID.randomUUID()}.bin") // never a name from the sender
        try {
            copy.parentFile?.mkdirs()
            val fits = checkNotNull(app.contentResolver.openInputStream(uri)).use { copyLimited(it, copy) }
            if (!fits) return@withContext Decoded.Failed(ImportError.TOO_LARGE)
            val result = copy.inputStream().use { reader.read(it) }
            if (result is Decoded.Ok) keep(result.value)
            result
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { // the disk, or whatever the app behind the address throws
            Decoded.Failed(ImportError.DAMAGED)
        } finally {
            copy.delete()
        }
    }

    override fun find(token: String): StagedImport? = synchronized(opened) { opened[token]?.staged }?.takeUnless(::isDiscarded)

    /** Files of a run that ended without an answer. Works once per process, so it never touches a file that is being read. */
    suspend fun deleteLeftovers() = withContext(Dispatchers.IO) {
        cleaning.withLock {
            if (!cleaned) stagingDir().listFiles()?.forEach { it.deleteRecursively() }
            cleaned = true
        }
    }

    /** Previews that were left without an answer do not pile up. */
    private suspend fun keep(staged: StagedImport) {
        val now = clock()
        val old = synchronized(opened) {
            opened.values.removeAll { isDiscarded(it.staged) }
            opened[staged.token] = Opened(staged, now)
            val extra = opened.size - MAX_OPEN
            opened.values.filterIndexed { i, it -> i < extra || now - it.at > MAX_AGE_MS }.onEach { opened.remove(it.staged.token) }
        }
        old.forEach { it.staged.discard() }
    }

    private fun isDiscarded(staged: StagedImport) = staged is SqliteStagedImport && staged.discarded.value

    /** Refuses our own providers, so nobody can make the app read one of its private files (threat T5). */
    private fun isFromAnotherApp(uri: Uri): Boolean {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false
        val authority = uri.authority?.substringAfterLast('@')?.takeIf { it.isNotEmpty() } ?: return false // "0@authority" names a user
        val own = app.packageName
        return !authority.startsWith(own) && app.packageManager.resolveContentProvider(authority, 0)?.packageName != own
    }

    /** False = too large. The size another app reports is not trusted; the bytes are counted. */
    private suspend fun copyLimited(input: InputStream, to: File): Boolean = to.outputStream().use { out ->
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > StashistaFormat.MAX_FILE) return false
            out.write(buffer, 0, n)
        }
        true
    }

    private companion object {
        const val MAX_OPEN = 3
        const val MAX_AGE_MS = 60 * 60_000L
    }
}
