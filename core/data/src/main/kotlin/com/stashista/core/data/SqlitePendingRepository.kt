package com.stashista.core.data

import android.content.ContentValues
import android.database.Cursor
import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.Failure
import com.stashista.core.model.PendingLink
import com.stashista.core.model.PendingRepository
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SaveExtras
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * The save queue (PLAN 4.3). A row leaves it only through [remove] or `LinkRepository.save` with its ID; a failed row stays
 * with its error and attempt count, and is never deleted by itself.
 */
class SqlitePendingRepository(
    private val db: StashistaDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) : PendingRepository {

    private fun select(d: android.database.sqlite.SQLiteDatabase, where: String, args: Array<String>, order: String, limit: String? = null): List<PendingLink> {
        val sql = "SELECT id, url, title, folder_path, added_at, attempts, last_error, extras FROM pending $where ORDER BY $order" + (limit?.let { " LIMIT $it" } ?: "")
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
        extras = PendingSql.decode(getString(7)),
    )

    override fun observeAll(): Flow<List<PendingLink>> = db.observe("pending") { select(it, "", emptyArray(), "added_at DESC, id DESC") }

    override fun observeCount(): Flow<Int> = db.observe("pending") { d -> d.rawQuery("SELECT COUNT(*) FROM pending", null).use { it.moveToFirst(); it.getInt(0) } }

    // Keys of the rows read so far, so that a save does not read the whole queue again. Only a hint: ids are never used
    // twice and an address never changes, so newer rows (saved or restored) are read here and every hit is checked.
    private val keys = HashMap<String, MutableList<Long>>()
    private var indexedTo = 0L

    override suspend fun hasKey(key: String): Boolean = db.read { d ->
        synchronized(keys) {
            d.rawQuery("SELECT id, url FROM pending WHERE id > ? ORDER BY id", arrayOf(indexedTo.toString())).use { c ->
                while (c.moveToNext()) {
                    indexedTo = c.getLong(0)
                    keys.getOrPut(CanonicalKeys.keyOf(c.getString(1))) { mutableListOf() } += indexedTo
                }
            }
            val ids = keys[key] ?: return@synchronized false
            ids.removeAll { id -> d.rawQuery("SELECT 1 FROM pending WHERE id = ?", arrayOf(id.toString())).use { !it.moveToFirst() } }
            ids.isNotEmpty()
        }
    }

    override suspend fun get(id: Long): PendingLink? = db.read { select(it, "WHERE id = ?", arrayOf(id.toString()), "id").firstOrNull() }

    /** Oldest first, skipping the rows being worked on. */
    override suspend fun next(excluding: Set<Long>): PendingLink? = db.read { d ->
        // The numbers are written into the query: Android 11 and older refuse more than 999 `?` marks.
        val where = if (excluding.isEmpty()) "" else "WHERE id NOT IN (${excluding.joinToString(",")})"
        select(d, where, emptyArray(), "added_at ASC, id ASC", "1").firstOrNull()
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

    override suspend fun addExtras(url: String, extras: SaveExtras): Boolean = db.write("pending") { d ->
        val clean = url.trim()
        val before = PendingSql.extras(d, "url = ?", clean) ?: return@write false
        val values = ContentValues().apply { put("extras", PendingSql.encode(before + extras)) }
        d.update("pending", values, "url = ?", arrayOf(clean)) > 0
    }

    override suspend fun remove(id: Long) {
        db.write("pending") { it.delete("pending", "id = ?", arrayOf(id.toString())) }
    }

    override suspend fun markFailed(id: Long, error: Failure) {
        db.write("pending") { it.execSQL("UPDATE pending SET attempts = attempts + 1, last_error = ? WHERE id = ?", arrayOf<Any>(error.name, id)) }
    }
}

/** The `extras` column of `pending`: one [SaveExtras] as JSON. */
internal object PendingSql {
    /** What the user chose for the waiting row, or null if there is no such row. */
    fun extras(d: android.database.sqlite.SQLiteDatabase, where: String, arg: String): SaveExtras? =
        d.rawQuery("SELECT extras FROM pending WHERE $where", arrayOf(arg)).use { if (it.moveToFirst()) decode(it.getString(0)) else null }

    fun encode(e: SaveExtras): String = JSONObject().put("tags", JSONArray(e.tags)).put("creatorName", e.creatorName)
        .put("price", e.price).put("brand", e.brand).put("category", e.category?.name).toString()

    fun decode(json: String?): SaveExtras {
        if (json == null) return SaveExtras()
        return try {
            val o = JSONObject(json)
            fun str(name: String) = if (o.has(name)) o.getString(name) else null
            val tags = o.getJSONArray("tags")
            SaveExtras(
                List(tags.length()) { tags.getString(it) }, str("creatorName"), str("price"), str("brand"),
                LinkCategory.entries.firstOrNull { it.name == str("category") },
            )
        } catch (e: JSONException) {
            SaveExtras() // an unreadable choice must never stop the link itself from being saved
        }
    }
}
