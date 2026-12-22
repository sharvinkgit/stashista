package com.stashista.core.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.TagSource

/**
 * Folder and tag statements shared by the link and folder repositories. Every function runs inside the caller's write
 * transaction (v1.2 `VaultDatabase`), so a change and its clean-up commit together.
 */
internal object FolderSql {
    const val SUBTREE = "folder_path = ? COLLATE NOCASE OR folder_path LIKE ? ESCAPE '\\'"

    fun escapeLike(value: String): String = buildString(value.length + 8) {
        value.forEach { ch ->
            if (ch == '\\' || ch == '%' || ch == '_') append('\\')
            append(ch)
        }
    }

    /** LIKE pattern for everything strictly below [path]. */
    fun below(path: String): String = escapeLike(path) + "/%"

    fun subtreeArgs(path: String): Array<String> = arrayOf(path, below(path))

    /** The stored spelling of the folder named [path], ignoring case. */
    fun find(db: SQLiteDatabase, path: String): String? {
        if (path.isBlank()) return null
        return db.rawQuery("SELECT path FROM folders WHERE path = ? LIMIT 1", arrayOf(path)).use { if (it.moveToFirst()) it.getString(0) else null }
    }

    private fun row(db: SQLiteDatabase, path: String): Triple<Long, FolderOrigin, String>? =
        db.rawQuery("SELECT id, origin, path FROM folders WHERE path = ? LIMIT 1", arrayOf(path)).use {
            if (it.moveToFirst()) Triple(it.getLong(0), FolderOrigin.fromName(it.getString(1)), it.getString(2)) else null
        }

    private val FolderOrigin.rank: Int get() = when (this) { FolderOrigin.AUTO -> 0; FolderOrigin.USER -> 1; FolderOrigin.DEFAULT -> 2 }

    /**
     * Makes every level of [normalizedPath] exist and returns the stored path (an existing spelling wins). New levels get
     * [origin], except the seeded default folders, which are always DEFAULT. With [upgradeExisting] the last level moves
     * up to a stronger origin (AUTO, USER, DEFAULT); it never moves down.
     */
    fun ensureTree(
        db: SQLiteDatabase,
        normalizedPath: String,
        now: Long,
        origin: FolderOrigin = FolderOrigin.AUTO,
        upgradeExisting: Boolean = true,
    ): String {
        val names = normalizedPath.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        var parent: String? = null
        names.forEachIndexed { index, name ->
            val candidate = if (parent == null) name else "$parent/$name"
            val wanted = if (FolderNormalizer.isDefaultFolder(candidate)) FolderOrigin.DEFAULT else origin
            val existing = row(db, candidate)
            parent = if (existing != null) {
                if (upgradeExisting && index == names.lastIndex && wanted.rank > existing.second.rank) {
                    db.execSQL("UPDATE folders SET origin = ? WHERE id = ?", arrayOf<Any>(wanted.name, existing.first))
                }
                existing.third
            } else {
                val values = ContentValues().apply {
                    put("path", candidate)
                    put("parent_path", parent)
                    put("origin", wanted.name)
                    put("created_at", now)
                }
                db.insertWithOnConflict("folders", null, values, SQLiteDatabase.CONFLICT_IGNORE)
                find(db, candidate) ?: candidate
            }
        }
        return parent.orEmpty()
    }

    /** The folder a link goes to: [rawPath] cleaned, or the default of its category when that leaves nothing. */
    fun resolve(
        db: SQLiteDatabase,
        category: LinkCategory,
        socialApp: String?,
        rawPath: String,
        now: Long,
        origin: FolderOrigin = FolderOrigin.AUTO,
        upgradeExisting: Boolean = false,
    ): String {
        val path = FolderNormalizer.normalizePath(rawPath).ifEmpty { FolderNormalizer.categoryDefault(category, socialApp) }
        return ensureTree(db, path, now, origin, upgradeExisting)
    }

    fun allPaths(db: SQLiteDatabase): List<String> =
        db.rawQuery("SELECT path FROM folders", null).use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }

    fun seedDefaults(db: SQLiteDatabase, now: Long) {
        FolderNormalizer.DEFAULT_FOLDERS.forEach { ensureTree(db, it, now, FolderOrigin.DEFAULT) }
    }

    /**
     * Deletes AUTO folders that hold no link (main or tag) and have no subfolder, from the bottom up. USER and DEFAULT
     * folders stay. Returns how many went.
     */
    fun deleteEmptyAuto(db: SQLiteDatabase): Int {
        val defaults = FolderNormalizer.DEFAULT_FOLDERS
        val where = "origin = 'AUTO' AND path NOT IN (${defaults.joinToString(",") { "?" }}) " +
            "AND NOT EXISTS (SELECT 1 FROM folders c WHERE c.parent_path = folders.path) " +
            "AND path NOT IN (SELECT folder_path FROM links) AND path NOT IN (SELECT folder_path FROM link_tags)"
        var total = 0
        repeat(FolderNormalizer.MAX_DEPTH + 1) {
            val gone = db.delete("folders", where, defaults.toTypedArray())
            if (gone == 0) return total
            total += gone
        }
        return total
    }

    // ---- links in folders ----

    /** Rewrites the folder of every link at or below [oldPath] so that [oldPath] becomes [newPath]. */
    fun replaceLinkPrefix(db: SQLiteDatabase, oldPath: String, newPath: String, now: Long) {
        db.compileStatement("UPDATE links SET folder_path = ? || substr(folder_path, ?), updated_at = ? WHERE $SUBTREE").use {
            it.bindString(1, newPath)
            it.bindLong(2, oldPath.codePointCount(0, oldPath.length) + 1L) // substr counts code points
            it.bindLong(3, now)
            it.bindString(4, oldPath)
            it.bindString(5, below(oldPath))
            it.executeUpdateDelete()
        }
    }

    /** Links below [prefix] whose spelling differs only in case from their folder row get the stored spelling. */
    fun canonicalizeLinkFolders(db: SQLiteDatabase, prefix: String) {
        db.execSQL(
            "UPDATE links SET folder_path = (SELECT f.path FROM folders f WHERE f.path = links.folder_path) " +
                "WHERE ($SUBTREE) AND EXISTS (SELECT 1 FROM folders f WHERE f.path = links.folder_path " +
                "AND f.path <> links.folder_path COLLATE BINARY)",
            arrayOf<Any>(prefix, below(prefix)),
        )
    }

    // ---- tags ----

    private class TagRow(val linkId: Long, val path: String, val source: TagSource, val createdAt: Long)

    /** Adds a tag unless it equals the link's main folder or exists. [stored] must be the stored spelling. */
    fun insertTag(db: SQLiteDatabase, linkId: Long, stored: String, source: TagSource, createdAt: Long): Boolean {
        if (stored.isBlank()) return false
        val main = db.rawQuery("SELECT folder_path FROM links WHERE id = ?", arrayOf(linkId.toString())).use { if (it.moveToFirst()) it.getString(0) else null }
            ?: return false
        if (main.equals(stored, ignoreCase = true)) return false
        val values = ContentValues().apply {
            put("link_id", linkId)
            put("folder_path", stored)
            put("source", source.name)
            put("created_at", createdAt)
        }
        return db.insertWithOnConflict("link_tags", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    /** Cleans [rawPath], makes the folder exist and tags the link. Returns the stored path, or null if nothing usable. */
    fun addTag(
        db: SQLiteDatabase, linkId: Long, rawPath: String, source: TagSource, createdAt: Long, now: Long,
        origin: FolderOrigin = if (source == TagSource.USER) FolderOrigin.USER else FolderOrigin.AUTO,
    ): String? {
        val path = FolderNormalizer.normalizePath(rawPath).ifEmpty { return null }
        val stored = ensureTree(db, path, now, origin)
        insertTag(db, linkId, stored, source, createdAt)
        return stored
    }

    fun deleteTagsInSubtree(db: SQLiteDatabase, path: String): Int =
        if (path.isBlank()) 0 else db.delete("link_tags", SUBTREE, subtreeArgs(path))

    private fun tagsInSubtree(db: SQLiteDatabase, path: String): List<TagRow> =
        db.rawQuery("SELECT link_id, folder_path, source, created_at FROM link_tags WHERE $SUBTREE", subtreeArgs(path)).use {
            generateSequence { if (it.moveToNext()) TagRow(it.getLong(0), it.getString(1), TagSource.fromName(it.getString(2)), it.getLong(3)) else null }.toList()
        }

    /** Tags at or below [oldPath] move to the same place below [newPath]. A tag that becomes the main folder is dropped. */
    fun replaceTagPrefix(db: SQLiteDatabase, oldPath: String, newPath: String) {
        val rows = tagsInSubtree(db, oldPath).ifEmpty { return }
        deleteTagsInSubtree(db, oldPath)
        rows.forEach { r ->
            val candidate = newPath + r.path.substring(minOf(oldPath.length, r.path.length))
            insertTag(db, r.linkId, find(db, candidate) ?: candidate, r.source, r.createdAt)
        }
    }

    /** Tags at or below [path] all become a tag on [target]. */
    fun moveTagsTo(db: SQLiteDatabase, path: String, target: String) {
        val rows = tagsInSubtree(db, path).ifEmpty { return }
        deleteTagsInSubtree(db, path)
        rows.forEach { insertTag(db, it.linkId, target, it.source, it.createdAt) }
    }

    /** Tags that equal their link's main folder are removed: for one link, or for all when [linkId] is null. */
    fun removeTagsEqualToMain(db: SQLiteDatabase, linkId: Long? = null) {
        val same = "EXISTS (SELECT 1 FROM links l WHERE l.id = link_tags.link_id AND link_tags.folder_path = l.folder_path)"
        if (linkId == null) db.execSQL("DELETE FROM link_tags WHERE $same") else db.execSQL("DELETE FROM link_tags WHERE link_id = ? AND $same", arrayOf<Any>(linkId))
    }
}
