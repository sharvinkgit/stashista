package com.stashista.core.security

import android.app.ActivityManager
import android.content.Context
import com.stashista.core.model.SafeLog
import com.stashista.core.model.SecretPurpose
import com.stashista.core.model.SecretStore
import com.stashista.core.model.ShredPart
import com.stashista.core.model.ShredResult
import com.stashista.core.model.ShredService
import com.stashista.core.model.ShredTarget
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileOutputStream

/**
 * Erases everything or chosen parts (SECURITY_PLAN 6.4). What was chosen is written to a marker file first, so that a shred the
 * phone interrupts is finished at the next start; every step can run twice. The Keystore keys go last.
 *
 * A part is Done only if each of its owners said so. A part that no target owns, and a target that fails or does not stop in
 * time, are reported. After a report the marker goes: a later start must not erase what was saved since.
 */
class AndroidShredService internal constructor(
    private val marker: () -> File, // a function: asking Android for the folder touches the disk
    private val secrets: SecretStore,
    private val targets: List<ShredTarget>,
    private val clearAppData: () -> Boolean,
    private val wipe: (keep: File) -> Boolean,
    private val closeApp: () -> Unit,
    private val io: CoroutineDispatcher,
) : ShredService {

    /** [targets]: everyone who owns data. [closeApp] ends the process, for when Android did not do it. */
    constructor(context: Context, secrets: SecretStore, targets: List<ShredTarget>, closeApp: () -> Unit) : this(
        { File(context.applicationContext.noBackupFilesDir, "shred.pending") }, secrets, targets,
        { context.applicationContext.getSystemService(ActivityManager::class.java).clearApplicationUserData() },
        { keep -> wipeAppFolders(context.applicationContext, keep) }, closeApp, Dispatchers.IO,
    )

    private val one = Mutex()

    override suspend fun shredEverything(): ShredResult = alone {
        mark(ALL)
        targets.forEach { attempt { stop(it) } }
        destroyKeys(ALL)
        // Android ends the app itself. If it refuses, the folders are emptied here and what is left stays marked for the next start.
        if (!attempt { check(clearAppData()) }) {
            if (wipe(marker()) && destroyKeys(ALL).isEmpty()) marker().delete()
            closeApp()
        }
        ShredResult.AppWillClose
    }

    override suspend fun shred(parts: Set<ShredPart>): ShredResult =
        if (parts.containsAll(ALL)) shredEverything() else alone { mark(parts); erase(parts) }

    override suspend fun finishInterrupted(): ShredResult? = alone {
        val file = marker()
        if (!file.exists()) return@alone null
        val names = file.readLines()
        val parts = ALL.filterTo(HashSet()) { it.name in names }
        if (!parts.containsAll(ALL)) return@alone erase(parts)
        // Not through Android again: if that failed to remove the marker, the app would close at every start.
        val clean = wipe(file) and destroyKeys(ALL).isEmpty()
        file.delete()
        if (!clean) return@alone ShredResult.Incomplete(ALL)
        closeApp() // libraries that started before us may still hold files that are gone
        ShredResult.AppWillClose
    }

    private suspend fun erase(parts: Set<ShredPart>): ShredResult {
        val left = parts.filterTo(HashSet()) { part -> targets.none { part in it.parts } }
        val chosen = targets.filter { it.parts.any(parts::contains) }
        targets.forEach { if (!attempt { stop(it) }) left += it.parts intersect parts }
        chosen.forEach { if (!attempt { it.erase(parts) }) left += it.parts intersect parts }
        left += destroyKeys(parts)
        // Before resume, not after: from there on new things can be saved, and a crash must not have them erased.
        if (!marker().delete() && marker().exists()) left += parts
        targets.forEach { attempt { it.resume() } }
        return if (left.isEmpty()) ShredResult.Done else ShredResult.Incomplete(left)
    }

    private suspend fun stop(target: ShredTarget) = withTimeout(STOP_MS) { target.stop() }

    /** The parts whose key is still there. */
    private suspend fun destroyKeys(parts: Set<ShredPart>): Set<ShredPart> =
        KEYS.filterTo(HashMap()) { (part, purpose) -> part in parts && !attempt { secrets.destroy(purpose) } }.keys

    /** On a full phone the marker may fail. Erasing still goes on: it is what frees the space. */
    private suspend fun mark(parts: Set<ShredPart>) = attempt {
        val file = marker()
        val new = File(file.path + ".new")
        FileOutputStream(new).use { out ->
            out.write(parts.joinToString("\n") { it.name }.toByteArray())
            out.fd.sync()
        }
        check(new.renameTo(file)) // whole or not there at all
    }

    private suspend fun attempt(step: suspend () -> Unit): Boolean = try {
        step()
        true
    } catch (e: Exception) { // also a timeout of ours; nobody can cancel a shred from outside
        SafeLog.w("Shred", "Step failed", e)
        false
    }

    private suspend fun <T> alone(block: suspend () -> T): T = withContext(NonCancellable + io) { one.withLock { block() } }

    private companion object {
        const val STOP_MS = 5_000L
        val ALL = ShredPart.entries.toSet()
        val KEYS = mapOf(ShredPart.API_KEYS to SecretPurpose.API_KEYS, ShredPart.PERSONAL_DETAILS to SecretPurpose.PERSONAL_DETAILS)
    }
}

/** Every file of the app except [keep]. False = something is left. */
internal fun wipeAppFolders(context: Context, keep: File): Boolean {
    val roots = listOf(context.dataDir, context.createDeviceProtectedStorageContext().dataDir) + context.externalCacheDirs + context.getExternalFilesDirs(null)
    val keptPaths = generateSequence(keep) { it.parentFile }.toSet()
    return roots.filterNotNull().flatMap { it.listFiles().orEmpty().toList() }
        .filter { it.name != "lib" } // on older phones a link to the app's own code
        .flatMap { it.walkBottomUp() }
        .count { it !in keptPaths && !it.delete() && it.exists() } == 0
}

/** Folders whose whole content goes with any of [parts], such as a cache or files made for sharing. */
class FolderShredTarget(override val parts: Set<ShredPart>, private vararg val folders: () -> File) : ShredTarget {
    override suspend fun stop() = Unit
    override suspend fun erase(parts: Set<ShredPart>) = withContext(Dispatchers.IO) {
        val left = folders.sumOf { folder -> folder().listFiles().orEmpty().count { !it.deleteRecursively() } }
        check(left == 0) { "files left" }
    }
    override suspend fun resume() = Unit
}
