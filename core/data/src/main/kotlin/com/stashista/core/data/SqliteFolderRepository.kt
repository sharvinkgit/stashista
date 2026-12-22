package com.stashista.core.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.stashista.core.model.Failure
import com.stashista.core.model.Folder
import com.stashista.core.model.FolderDeleteImpact
import com.stashista.core.model.FolderDeleteMode
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderRepository
import com.stashista.core.model.Outcome
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Folders in SQLite (PLAN 4.2). Names compare without case and the stored spelling wins. Rename, move and delete change
 * folders, main folders of links and tag folders in one transaction, followed by the clean-up of empty AUTO folders.
 * Links removed together with their folder are announced through [deleted] after the commit.
 */
class SqliteFolderRepository(
    private val db: StashistaDatabase,
    private val deleted: DeletedKeys = DeletedKeys(),
    private val now: () -> Long = System::currentTimeMillis,
) : FolderRepository {

    private val tables = arrayOf("folders", "links", "link_tags", "my_profile_links", "ai_queue", "removed_links")

    override fun observeAll(): Flow<List<Folder>> = db.observe("folders") { d ->
        d.rawQuery("SELECT id, path, origin, created_at FROM folders ORDER BY path COLLATE NOCASE", null).use { c ->
            generateSequence {
                if (c.moveToNext()) Folder(c.getLong(0), c.getString(1), FolderOrigin.fromName(c.getString(2)), c.getLong(3)) else null
            }.toList()
        }
    }

    override suspend fun paths(): List<String> = db.read { d ->
        d.rawQuery("SELECT path FROM folders ORDER BY path COLLATE NOCASE", null).use { c ->
            generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList()
        }
    }

    /** Creates the default tree where it is missing (PARITY D01). The app calls this once at start. */
    suspend fun seedDefaults() = db.write("folders") { FolderSql.seedDefaults(it, now()) }

    /** Start-up sweep (v1.2 StartupUpgrader): removes AUTO folders that hold nothing. Returns how many went. */
    suspend fun cleanupEmptyAutoFolders(): Int = db.write("folders") { FolderSql.deleteEmptyAuto(it) }

    override suspend fun ensure(rawPath: String, origin: FolderOrigin): String {
        val path = FolderNormalizer.normalizePath(rawPath).ifEmpty { FolderNormalizer.ROOT_WEBSITES }
        return db.write("folders") { FolderSql.ensureTree(it, path, now(), origin) }
    }

    override suspend fun create(parentPath: String?, name: String): Outcome<String> {
        nameProblem(name)?.let { return Outcome.Failed(it) }
        val segment = FolderNormalizer.normalizeSegment(name)
        val parent = parentPath?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
        val cleanParent = parent?.let { FolderNormalizer.normalizePath(it) }.orEmpty()
        if (parent != null && cleanParent.isEmpty()) return Outcome.Failed(Failure.INVALID_PARENT)
        if (FolderNormalizer.ancestorsAndSelf(cleanParent).size >= FolderNormalizer.MAX_DEPTH) return Outcome.Failed(Failure.TOO_DEEP)
        val path = FolderNormalizer.normalizePath(if (parent == null) segment else "$cleanParent/$segment")
        if (path.isEmpty()) return Outcome.Failed(Failure.INVALID_NAME)
        return db.write("folders") { d ->
            if (FolderSql.find(d, path) != null) {
                Outcome.Failed(Failure.ALREADY_EXISTS)
            } else {
                Outcome.Ok(FolderSql.ensureTree(d, path, now(), FolderOrigin.USER))
            }
        }
    }

    override suspend fun rename(path: String, newName: String): Outcome<String> {
        nameProblem(newName)?.let { return Outcome.Failed(it) }
        val segment = FolderNormalizer.normalizeSegment(newName)
        return tx { d ->
            val stored = findStored(d, path) ?: return@tx Outcome.Failed(Failure.NOT_FOUND)
            val parent = FolderNormalizer.parentOf(stored)
            relocate(d, stored, FolderNormalizer.normalizePath(if (parent == null) segment else "$parent/$segment"))
        }
    }

    override suspend fun move(path: String, newParentPath: String?): Outcome<String> = tx { d ->
        val stored = findStored(d, path) ?: return@tx Outcome.Failed(Failure.NOT_FOUND)
        val parent = newParentPath?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }?.let {
            findStored(d, it) ?: return@tx Outcome.Failed(Failure.INVALID_PARENT)
        }
        if (parent != null && FolderNormalizer.isSameOrDescendant(parent, stored)) return@tx Outcome.Failed(Failure.INSIDE_ITSELF)
        val depthBelow = d.rawQuery("SELECT path FROM folders WHERE path = ? COLLATE NOCASE OR path LIKE ? ESCAPE '\\'", FolderSql.subtreeArgs(stored)).use { c ->
            generateSequence { if (c.moveToNext()) c.getString(0).count { it == '/' } else null }.maxOrNull() ?: 0
        } - stored.count { it == '/' }
        val parentDepth = parent?.let { FolderNormalizer.ancestorsAndSelf(it).size } ?: 0
        if (parentDepth + 1 + depthBelow > FolderNormalizer.MAX_DEPTH) return@tx Outcome.Failed(Failure.TOO_DEEP)
        val name = FolderNormalizer.nameOf(stored)
        relocate(d, stored, FolderNormalizer.normalizePath(if (parent == null) name else "$parent/$name"))
    }

    override suspend fun delete(path: String, mode: FolderDeleteMode): Outcome<Unit> = tx { d, gone ->
        val stored = findStored(d, path) ?: return@tx Outcome.Failed(Failure.NOT_FOUND)
        val t = now()
        val args = FolderSql.subtreeArgs(stored)
        val parent = FolderNormalizer.parentOf(stored)?.let { FolderSql.find(d, it) ?: it }
        d.delete("folders", "path = ? OR path LIKE ? ESCAPE '\\'", args)
        when (mode) {
            FolderDeleteMode.DELETE_LINKS -> {
                // Links whose main folder is inside go to Recently removed with all their tags; tag-only links lose just the tag.
                val ids = d.rawQuery("SELECT id FROM links WHERE ${FolderSql.SUBTREE}", args)
                    .use { c -> generateSequence { if (c.moveToNext()) c.getLong(0) else null }.toList() }
                gone += RemovedSql.moveAway(d, ids, t)
                FolderSql.deleteTagsInSubtree(d, stored)
            }
            FolderDeleteMode.MOVE_LINKS_TO_PARENT -> {
                // A top folder has no parent: its links go to the default root, "Websites" when it is not one.
                val target = FolderSql.ensureTree(d, parent ?: if (FolderNormalizer.isDefaultFolder(stored)) stored else FolderNormalizer.ROOT_WEBSITES, t)
                val values = ContentValues().apply {
                    put("folder_path", target)
                    put("updated_at", t)
                }
                d.update("links", values, FolderSql.SUBTREE, args)
                if (parent != null) FolderSql.moveTagsTo(d, stored, target) else FolderSql.deleteTagsInSubtree(d, stored)
                FolderSql.removeTagsEqualToMain(d)
            }
        }
        FolderSql.seedDefaults(d, t) // a default folder is added back
        FolderSql.deleteEmptyAuto(d)
        Outcome.Ok(Unit)
    }

    override suspend fun deleteImpact(path: String): FolderDeleteImpact = db.read { d ->
        val stored = findStored(d, path) ?: return@read FolderDeleteImpact(0, 0, 0)
        val args = FolderSql.subtreeArgs(stored)
        fun count(sql: String, a: Array<String>) = d.rawQuery(sql, a).use { it.moveToFirst(); it.getInt(0) }
        FolderDeleteImpact(
            subfolders = count("SELECT COUNT(*) FROM folders WHERE path LIKE ? ESCAPE '\\'", arrayOf(args[1])),
            mainLinks = count("SELECT COUNT(*) FROM links WHERE ${FolderSql.SUBTREE}", args),
            taggedOnlyLinks = count(
                "SELECT COUNT(DISTINCT link_id) FROM link_tags WHERE (${FolderSql.SUBTREE}) " +
                    "AND link_id NOT IN (SELECT id FROM links WHERE ${FolderSql.SUBTREE})",
                args + args,
            ),
        )
    }

    // ---- inside a transaction ----

    private fun nameProblem(name: String): Failure? = when {
        name.isBlank() -> Failure.EMPTY_NAME
        name.trim().length > FolderNormalizer.MAX_SEGMENT_LENGTH -> Failure.NAME_TOO_LONG
        '/' in name || '\\' in name -> Failure.INVALID_NAME
        FolderNormalizer.normalizeSegment(name).isEmpty() -> Failure.INVALID_NAME
        else -> null
    }

    private fun findStored(d: SQLiteDatabase, raw: String): String? {
        val clean = raw.trim().trimEnd('/')
        if (clean.isEmpty()) return null
        return FolderSql.find(d, clean) ?: FolderNormalizer.normalizePath(clean).takeIf { it.isNotEmpty() }?.let { FolderSql.find(d, it) }
    }

    /**
     * Moves the folder [stored] and everything below it to [newPath] (cleaned). A folder that already exists there takes
     * the moved one in (merge). Links and tags follow. The result is a USER folder: the user named it.
     */
    private fun relocate(d: SQLiteDatabase, stored: String, newPath: String): Outcome<String> {
        when {
            newPath.isEmpty() -> return Outcome.Failed(Failure.INVALID_NAME)
            newPath == stored -> return Outcome.Ok(stored)
            !newPath.equals(stored, ignoreCase = true) &&
                (FolderNormalizer.isSameOrDescendant(newPath, stored) || FolderNormalizer.isSameOrDescendant(stored, newPath)) ->
                return Outcome.Failed(Failure.INSIDE_ITSELF)
        }
        val t = now()
        val newParent = FolderNormalizer.parentOf(newPath)?.let { FolderSql.ensureTree(d, it, t) }
        val newRootCandidate = if (newParent == null) FolderNormalizer.nameOf(newPath) else "$newParent/${FolderNormalizer.nameOf(newPath)}"
        val rows = d.rawQuery("SELECT id, path FROM folders WHERE path = ? OR path LIKE ? ESCAPE '\\'", FolderSql.subtreeArgs(stored)).use { c ->
            generateSequence { if (c.moveToNext()) c.getLong(0) to c.getString(1) else null }.toList()
        }.sortedWith(compareBy<Pair<Long, String>>({ it.second.count { ch -> ch == '/' } }, { it.second.length })) // parents first

        val mapped = HashMap<String, String>() // old path (lower case) to its new stored path
        for ((id, oldPath) in rows) {
            val target: String
            val targetParent: String?
            if (oldPath.equals(stored, ignoreCase = true)) {
                target = newRootCandidate
                targetParent = newParent
            } else {
                val oldParent = FolderNormalizer.parentOf(oldPath) ?: continue
                targetParent = mapped[oldParent.lowercase()] ?: (newRootCandidate + oldParent.substring(stored.length))
                target = "$targetParent/${FolderNormalizer.nameOf(oldPath)}"
            }
            val existing = d.rawQuery("SELECT id, path FROM folders WHERE path = ? LIMIT 1", arrayOf(target)).use { if (it.moveToFirst()) it.getLong(0) to it.getString(1) else null }
            if (existing != null && existing.first != id) {
                d.delete("folders", "id = ?", arrayOf(id.toString())) // merge: the folder already there stays
                mapped[oldPath.lowercase()] = existing.second
            } else {
                val values = ContentValues().apply {
                    put("path", target)
                    put("parent_path", targetParent)
                }
                d.update("folders", values, "id = ?", arrayOf(id.toString()))
                mapped[oldPath.lowercase()] = target
            }
        }
        val newRoot = mapped[stored.lowercase()] ?: FolderSql.ensureTree(d, newRootCandidate, t)
        FolderSql.replaceLinkPrefix(d, stored, newRoot, t)
        FolderSql.canonicalizeLinkFolders(d, newRoot)
        FolderSql.replaceTagPrefix(d, stored, newRoot)
        FolderSql.removeTagsEqualToMain(d)
        d.execSQL("UPDATE folders SET origin = 'USER' WHERE path = ? AND origin = 'AUTO'", arrayOf<Any>(newRoot))
        FolderSql.deleteEmptyAuto(d)
        return Outcome.Ok(newRoot)
    }

    private suspend fun <T> tx(block: (SQLiteDatabase) -> T): T = tx { d, _ -> block(d) }

    private suspend fun <T> tx(block: (SQLiteDatabase, MutableSet<String>) -> T): T = withContext(NonCancellable) {
        val gone = HashSet<String>()
        val result = db.write(*tables) { d ->
            gone.clear()
            block(d, gone)
        }
        deleted.announce(gone)
        result
    }
}
