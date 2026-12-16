package com.stashista.core.data

import android.content.ContentValues
import android.database.Cursor
import com.stashista.core.model.Failure
import com.stashista.core.model.PendingLink
import com.stashista.core.model.PendingRepository
import kotlinx.coroutines.flow.Flow

/**
 * The save queue (PLAN 4.3). A row leaves it only through [remove] or `LinkRepository.save` with its ID; a failed row stays
 * with its error and attempt count, and is never deleted by itself.
 */
class SqlitePendingRepository(
    private val db: StashistaDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) : PendingRepository {

    private fun select(d: android.database.sqlite.SQLiteDatabase, where: String, args: Array<String>, order: String, limit: String? = null): List<PendingLink> {
        val sql = "SELECT id, url, title, folder_path, added_at, attempts, last_error FROM pending $where ORDER BY $order" + (limit?.let { " LIMIT $it" } ?: "")
        return d.rawQuery(sql, args).use { c -> generateSequence { if (c.moveToNext()) c.toPending() else null }.toList() }
    }

    private fun Cursor.toPending() = PendingLink(
        id = getLong(0),
        url = getString(1),
        title = if (isNull(2)) null else getString(2),
        folderPath = if (isNull(3)) null else getString(3),
        addedAt = getLong(4),
        attempts = getInt(5),
        lastError = if (isNull(6)) null else Failure.entries.firstOrNull { it.name == getString(6) },
    )

    override fun observeAll(): Flow<List<PendingLink>> = db.observe("pending") { select(it, "", emptyArray(), "added_at DESC, id DESC") }

    override fun observeCount(): Flow<Int> = db.observe("pending") { d -> d.rawQuery("SELECT COUNT(*) FROM pending", null).use { it.moveToFirst(); it.getInt(0) } }

    /** Oldest first, skipping the rows being worked on. */
    override suspend fun next(excluding: Set<Long>): PendingLink? = db.read { d ->
        val marks = excluding.joinToString(",") { "?" }
        val where = if (excluding.isEmpty()) "" else "WHERE id NOT IN ($marks)"
        select(d, where, excluding.map { it.toString() }.toTypedArray(), "added_at ASC, id ASC", "1").firstOrNull()
    }

    /** A known URL keeps its row; a given title or folder replaces the old one. A blank [url] is not queued: returns -1. */
    override suspend fun add(url: String, title: String?, folderPath: String?): Long {
        val clean = url.trim()
        if (clean.isEmpty()) return -1L
        val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() }
        val cleanFolder = folderPath?.trim()?.takeIf { it.isNotEmpty() }
        return db.write("pending") { d ->
            val known = d.rawQuery("SELECT id FROM pending WHERE url = ?", arrayOf(clean)).use { if (it.moveToFirst()) it.getLong(0) else null }
            if (known != null) {
                val values = ContentValues()
                cleanTitle?.let { values.put("title", it) }
                cleanFolder?.let { values.put("folder_path", it) }
                if (values.size() > 0) d.update("pending", values, "id = ?", arrayOf(known.toString()))
                known
            } else {
                val values = ContentValues().apply {
                    put("url", clean)
                    put("title", cleanTitle)
                    put("folder_path", cleanFolder)
                    put("added_at", now())
                }
                d.insertOrThrow("pending", null, values)
            }
        }
    }

    override suspend fun remove(id: Long) {
        db.write("pending") { it.delete("pending", "id = ?", arrayOf(id.toString())) }
    }

    override suspend fun markFailed(id: Long, error: Failure) {
        db.write("pending") { it.execSQL("UPDATE pending SET attempts = attempts + 1, last_error = ? WHERE id = ?", arrayOf<Any>(error.name, id)) }
    }
}
