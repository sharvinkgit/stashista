package com.stashista.core.share

import android.system.ErrnoException
import android.system.OsConstants
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderSources
import com.stashista.core.model.FolderTree
import com.stashista.core.model.LinkPrivacyScanner
import com.stashista.core.model.Outcome
import com.stashista.core.model.ProfileRepository
import com.stashista.core.model.SettingsRepository
import com.stashista.core.model.SharePlan
import com.stashista.core.model.SharePlanner
import com.stashista.core.model.SharedLinks
import com.stashista.core.model.SharedProfile
import com.stashista.core.model.StashistaFileWriter
import com.stashista.core.model.Usernames
import com.stashista.core.model.allFolderPaths
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Shows what would be sent, then writes exactly that into a `.stashista` file in [outDir]. */
class DefaultSharePlanner(
    private val sources: FolderSources,
    private val profiles: ProfileRepository,
    private val settings: SettingsRepository,
    private val outDir: () -> File,
    private val toContentUri: (File) -> String,
    private val photos: () -> File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val writer: StashistaFileWriter = DefaultStashistaFileWriter(),
) : SharePlanner {

    override suspend fun plan(ref: FolderSourceRef): SharePlan = withContext(Dispatchers.Default) {
        val source = sources.open(ref)
        val (links, others) = source.observeLinks(null).first().partition(SharedLinks::canShare)
        val counts = FolderCounts().apply { links.forEach { add(it.allFolderPaths) } }
        // A folder that holds only things that stay here is not named in the file either.
        val nodes = source.observeTree().first().nodes.mapNotNull { node ->
            counts.on(node).takeIf { it.totalLinks > 0 || node.totalLinks == 0 }
        }
        val warnings = buildMap {
            for (link in links) LinkPrivacyScanner.scan(LinkPrivacyScanner.cleanForSharing(link.url))?.let { put(link.id, it) }
        }
        SharePlan(ref, FolderTree(nodes, links.size), warnings, links, others.size)
    }

    /** NOT_FOUND = nothing chosen, or the collection is gone. EMPTY_NAME = the person has no username yet. */
    override suspend fun createFile(
        plan: SharePlan,
        folders: Set<String>,
        includeLinks: Set<Long>,
        withPhoto: Boolean,
    ): Outcome<String> = withContext(Dispatchers.IO) {
        val ticked = folders.mapTo(HashSet()) { it.lowercase() }
        val paths = plan.tree.nodes.map { it.path }.filter { it.lowercase() in ticked }
        val links = plan.chosen(folders, includeLinks)
        if (paths.isEmpty() && links.isEmpty()) return@withContext Outcome.Failed(Failure.NOT_FOUND)
        val header = when (val header = header(plan.ref, withPhoto)) {
            is Outcome.Failed -> return@withContext header
            is Outcome.Ok -> header.value
        }
        val shared = links.asFlow().map { link ->
            SharedLinks.from(link).let { it.copy(folders = it.folders.filter { path -> path.lowercase() in ticked }) }
        }
        val folder = File(outDir(), UUID.randomUUID().toString())
        var done = false
        try {
            deleteOldFiles()
            if (!folder.mkdirs()) throw IOException()
            val file = File(folder, fileName(header.name))
            writer.write(header, paths, shared, file.outputStream())
            if (file.length() > StashistaFormat.MAX_FILE) throw TooLargeToShare()
            Outcome.Ok(toContentUri(file)).also { done = true }
        } catch (_: TooLargeToShare) {
            Outcome.Failed(Failure.TOO_LARGE)
        } catch (e: IOException) {
            val full = (e.cause as? ErrnoException)?.errno == OsConstants.ENOSPC
            Outcome.Failed(if (full) Failure.STORAGE_FULL else Failure.STORAGE)
        } finally {
            if (!done) folder.deleteRecursively()
        }
    }

    /** Files made more than 24 hours ago. The app that got one may still be reading a newer one. Also for the start of the app. */
    suspend fun deleteOldFiles() = withContext(Dispatchers.IO) {
        val limit = clock() - 24 * 60 * 60_000L
        outDir().listFiles { file -> file.lastModified() < limit }?.forEach { it.deleteRecursively() }
        Unit
    }

    private suspend fun header(ref: FolderSourceRef, withPhoto: Boolean): Outcome<SharedProfile> {
        val today = Instant.ofEpochMilli(clock()).atZone(ZoneId.systemDefault()).toLocalDate().toString()
        if (ref is FolderSourceRef.SavedProfile) { // passed on under the name of the person who made it
            val saved = profiles.saved(ref.id) ?: return Outcome.Failed(Failure.NOT_FOUND)
            val photo = if (withPhoto) photo(saved.photoFile) else null
            return Outcome.Ok(SharedProfile(saved.library, saved.shareId, saved.ownerName, saved.name, saved.about, today, photo))
        }
        val owner = settings.settings.filterNotNull().first().username?.takeIf(Usernames::isValid)
            ?: return Outcome.Failed(Failure.EMPTY_NAME)
        return when (ref) {
            is FolderSourceRef.MyProfile -> {
                val mine = profiles.mine(ref.id) ?: return Outcome.Failed(Failure.NOT_FOUND)
                val photo = if (withPhoto) photo(mine.photoFile) else null
                Outcome.Ok(SharedProfile(false, mine.shareId, owner, mine.name, mine.about, today, photo))
            }
            FolderSourceRef.Library -> {
                val id = UUID.randomUUID().toString().replace("-", "") // new each time, so two shares cannot be linked
                Outcome.Ok(SharedProfile(true, id, owner, null, null, today, null))
            }
            else -> Outcome.Failed(Failure.NOT_FOUND) // a preview is not ours to pass on yet
        }
    }

    /** A picture PhotoSanitizer made. [name] is data: only a plain file name inside the photo folder is read. */
    private fun photo(name: String?): ByteArray? {
        if (name == null || name != File(name).name) return null
        val file = File(photos(), name)
        return if (file.isFile && file.length() <= StashistaFormat.MAX_PHOTO) file.readBytes().takeIf(StashistaFormat::isJpeg) else null
    }

    private fun fileName(name: String?): String {
        val safe = name.orEmpty().replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
        return (if (safe.any { it.isLetterOrDigit() }) safe else "Link-Nest") + ".stashista"
    }
}
