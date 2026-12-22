// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.core.security

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.Settings
import com.stashista.core.model.BackupContent
import com.stashista.core.model.BackupContentException
import com.stashista.core.model.BackupError
import com.stashista.core.model.BackupPassword
import com.stashista.core.model.BackupResult
import com.stashista.core.model.BackupService
import com.stashista.core.model.DataCounts
import com.stashista.core.model.SafeLog
import com.stashista.core.model.SettingsRepository
import com.stashista.core.model.ShredPart
import com.stashista.core.model.ShredTarget
import com.stashista.core.security.BackupLayout.fail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipException

/** Files chosen by the person. The app behind an address is not trusted: any call can throw anything. */
internal interface BackupFiles {
    fun read(address: String): InputStream
    fun write(address: String): OutputStream // empties the file first
    fun delete(address: String)
}

/**
 * Encrypted backups (SECURITY_PLAN 5): database, gzip, encryption, file, always as a stream. Plain content never touches the disk;
 * the copy in [workDir] is the encrypted file as it was chosen. One job runs at a time.
 *
 * As a [ShredTarget] it waits for a running job, then drops that copy and its key. Use one instance.
 */
class FileBackupService internal constructor(
    private val files: BackupFiles,
    private val workDir: () -> File, // a function: asking Android for the folder touches the disk
    private val deviceId: () -> String?,
    private val content: BackupContent,
    private val settings: SettingsRepository,
    private val onImported: () -> Unit,
    private val io: CoroutineDispatcher,
    private val clock: () -> Long,
) : BackupService, ShredTarget {

    /** [onImported] runs after each import: start the save queue, links may be waiting in it. */
    constructor(context: Context, content: BackupContent, settings: SettingsRepository, onImported: () -> Unit) : this(
        AndroidBackupFiles(context.applicationContext), { File(context.applicationContext.cacheDir, "backup") },
        { androidId(context.applicationContext) }, content, settings, onImported, Dispatchers.IO, System::currentTimeMillis,
    )

    private class Copy(val file: File, val header: ByteArray) {
        val token = UUID.randomUUID().toString()
        var key: ByteArray? = null
    }

    private val one = Mutex()
    private var opened: Copy? = null

    override suspend fun export(target: String, password: CharArray) = job(password) {
        var key: ByteArray? = null
        var started = false
        try {
            if (BackupPassword.isWeak(password)) fail(BackupError.WEAK_PASSWORD)
            val id = deviceId() ?: fail(BackupError.NO_DEVICE_ID)
            val header = BackupLayout.newHeader(id)
            key = BackupLayout.fileKey(password, header, id)
            val counts = PieceWriter(header, key) { files.write(target).also { started = true } }.use { pieces ->
                val gzip = GZIPOutputStream(pieces, BUFFER) // not closed after an error: that would write its end into the file
                content.write(gzip).also { gzip.finish(); pieces.finish() }
            }
            readBack(target, key)
            withContext(NonCancellable) { noteDate() }
            counts
        } catch (e: Throwable) {
            removeUnfinished(target, started)
            throw e
        } finally {
            key?.fill(0)
        }
    }

    /** Reads the finished file back from where it was put: SHA-256, every piece and the gzip check. */
    private suspend fun readBack(target: String, key: ByteArray) {
        try {
            val copy = copy(target)
            try {
                plain(copy, key).use { input ->
                    val buffer = ByteArray(BUFFER)
                    while (input.read(buffer) >= 0) currentCoroutineContext().ensureActive()
                }
            } finally {
                copy.file.delete()
            }
        } catch (e: BackupContentException) {
            fail(BackupError.STORAGE) // not what was written; the reasons of an import would confuse here
        }
    }

    private suspend fun noteDate() = try {
        settings.update { it.copy(lastBackupAt = clock()) }
    } catch (e: Exception) { // the backup itself is good
        SafeLog.w(TAG, "Backup date not stored", e)
    }

    /** An older backup under the chosen name stays if nothing was written to it yet. */
    private fun removeUnfinished(target: String, started: Boolean) {
        try {
            if (started || files.read(target).use { it.read() } < 0) files.delete(target)
        } catch (e: Exception) { // what is left has no valid end, so no import accepts it
            SafeLog.w(TAG, "Unfinished backup not removed", e)
        }
    }

    override suspend fun check(source: String) = job {
        forget()
        val copy = copy(source)
        opened = copy
        try {
            val id = deviceId() ?: fail(BackupError.NO_DEVICE_ID)
            if (!BackupLayout.isFromThisPhone(copy.header, id)) fail(BackupError.OTHER_PHONE)
        } catch (e: Throwable) {
            forget()
            throw e
        }
        copy.token
    }

    override suspend fun preview(token: String, password: CharArray) = job(password) {
        val copy = find(token)
        val key = BackupLayout.fileKey(password, copy.header, deviceId() ?: fail(BackupError.NO_DEVICE_ID))
        plain(copy, key).use { content.count(it) }.also { copy.key = key }
    }

    override suspend fun import(token: String) = job {
        val copy = find(token)
        val counts = plain(copy, copy.key ?: fail(BackupError.STORAGE)).use { content.read(it) }
        forget()
        onImported()
        counts
    }

    override suspend fun discard(token: String) = withContext(io) {
        one.withLock { if (opened?.token == token) forget() }
    }

    private fun find(token: String): Copy = opened?.takeIf { it.token == token } ?: fail(BackupError.STORAGE)

    private fun forget() {
        opened?.key?.fill(0)
        opened = null
        workDir().deleteRecursively()
    }

    private suspend fun <T> job(password: CharArray? = null, block: suspend () -> T): BackupResult<T> = try {
        withContext(io) { one.withLock { BackupResult.Ok(block()) } }
    } catch (e: CancellationException) {
        throw e
    } catch (e: BackupContentException) {
        BackupResult.Failed(e.error)
    } catch (e: Exception) {
        SafeLog.w(TAG, "Backup step failed", e)
        BackupResult.Failed(if (e is ZipException || e is EOFException) BackupError.DAMAGED else BackupError.STORAGE)
    } finally {
        password?.fill('\u0000')
    }

    /** Copies the chosen file, so that it cannot change between the checks and the import. Sizes are counted, never believed. */
    private suspend fun copy(source: String): Copy {
        val dir = workDir().apply { mkdirs() }
        val file = File(dir, UUID.randomUUID().toString())
        try {
            val header = ByteArray(BackupLayout.HEADER)
            files.read(source).use { input ->
                file.outputStream().use { out ->
                    var n = 0
                    while (n < header.size) {
                        val read = input.read(header, n, header.size - n)
                        if (read < 0) break
                        n += read
                    }
                    BackupLayout.checkStart(header, n) // a wrong file is refused here, however large it is
                    out.write(header)
                    var size = n.toLong()
                    val buffer = ByteArray(BUFFER)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        n = input.read(buffer)
                        if (n < 0) break
                        size += n
                        if (size > BackupLayout.MAX_FILE) fail(BackupError.TOO_LARGE)
                        out.write(buffer, 0, n)
                    }
                    if (size < BackupLayout.HEADER + BackupLayout.TAG + BackupLayout.DIGEST) fail(BackupError.DAMAGED)
                }
            }
            checkDigest(file)
            BackupLayout.checkFields(header)
            return Copy(file, header)
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
    }

    private suspend fun checkDigest(file: File) {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER)
        var left = file.length() - BackupLayout.DIGEST
        file.inputStream().use { input ->
            while (left > 0) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                if (n < 0) fail(BackupError.DAMAGED)
                digest.update(buffer, 0, n)
                left -= n
            }
            if (!digest.digest().contentEquals(input.readBytes())) fail(BackupError.DAMAGED)
        }
    }

    private fun plain(copy: Copy, key: ByteArray): InputStream {
        val pieces = PieceReader(copy.file, copy.header, key)
        try {
            return object : FilterInputStream(GZIPInputStream(pieces, BUFFER)) {
                override fun read(): Int = ended(super.read())
                override fun read(b: ByteArray, off: Int, len: Int): Int = ended(super.read(b, off, len))

                /** gzip can end before the file does: the end counts only when the last piece passed its check too. */
                private fun ended(n: Int): Int = n.also { if (n < 0 && pieces.read() >= 0) fail(BackupError.DAMAGED) }
            }
        } catch (e: Throwable) {
            pieces.close()
            throw e
        }
    }

    // ---- shred ----

    override val parts = setOf(ShredPart.LINKS, ShredPart.PROFILES, ShredPart.API_KEYS, ShredPart.PERSONAL_DETAILS, ShredPart.HISTORY)
    override suspend fun stop() = one.withLock { }
    override suspend fun erase(parts: Set<ShredPart>) = withContext(io) {
        one.withLock { forget() }
        check(!workDir().exists()) { "copy not erased" }
    }
    override suspend fun resume() = Unit

    private companion object {
        const val TAG = "Backup"
        const val BUFFER = 64 * 1024

        /** Bound into the key on purpose: a backup opens only on the phone that made it. Never logged, never in the file. */
        @SuppressLint("HardwareIds")
        fun androidId(context: Context): String? =
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)?.lowercase()
                ?.takeUnless { it.isBlank() || it == "9774d56d682e549c" } // one value that many faulty phones share
    }
}

private class AndroidBackupFiles(private val context: Context) : BackupFiles {
    private val resolver: ContentResolver get() = context.contentResolver

    override fun read(address: String): InputStream = resolver.openInputStream(uri(address)) ?: throw IOException("no stream")
    override fun write(address: String): OutputStream = resolver.openOutputStream(uri(address), "wt") ?: throw IOException("no stream")

    override fun delete(address: String) {
        val uri = uri(address)
        if (DocumentsContract.isDocumentUri(context, uri)) DocumentsContract.deleteDocument(resolver, uri) else resolver.delete(uri, null, null)
    }

    /** Only another app's content://: a hostile picker could name one of our own files, to be overwritten (threat T5). */
    private fun uri(address: String): Uri {
        val uri = Uri.parse(address)
        val owner = uri.authority.orEmpty().substringAfterLast('@') // "0@com.example" names the phone user too
        val own = context.packageName
        val allowed = uri.scheme == ContentResolver.SCHEME_CONTENT && owner.isNotEmpty() && owner != own && !owner.startsWith("$own.") &&
            context.packageManager.resolveContentProvider(owner, 0)?.packageName != own
        if (!allowed) throw IOException("address refused")
        return uri
    }
}
