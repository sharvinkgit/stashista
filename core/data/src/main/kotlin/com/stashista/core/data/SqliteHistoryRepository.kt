package com.stashista.core.data

import android.content.ContentValues
import com.stashista.core.model.HistoryEntry
import com.stashista.core.model.HistoryRepository
import kotlinx.coroutines.flow.Flow

/**
 * Browser history as in v1.2 (PARITY K13): 1,000 kept, the same page twice in a row is one entry (trailing "/" ignored),
 * and `about:`, `data:`, `javascript:` and `blob:` addresses are not recorded.
 */
class SqliteHistoryRepository(
    private val db: StashistaDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) : HistoryRepository {

    override fun observeRecent(limit: Int): Flow<List<HistoryEntry>> {
        val max = limit.coerceIn(1, MAX_ROWS)
        return db.observe("history") { d ->
            d.rawQuery("SELECT id, url, title, visited_at FROM history ORDER BY visited_at DESC, id DESC LIMIT ?", arrayOf(max.toString())).use { c ->
                buildList { while (c.moveToNext()) add(HistoryEntry(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3))) }
            }
        }
    }

    override suspend fun record(url: String, title: String?) {
        val clean = url.trim()
        if (clean.isEmpty() || IGNORED.any { clean.startsWith(it, ignoreCase = true) }) return
        val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() }
        db.write("history") { d ->
            val time = now()
            val latest = d.rawQuery("SELECT id, url FROM history ORDER BY visited_at DESC, id DESC LIMIT 1", null).use {
                if (it.moveToFirst()) it.getLong(0) to it.getString(1) else null
            }
            if (latest != null && latest.second.trimEnd('/') == clean.trimEnd('/')) {
                val row = ContentValues().apply {
                    put("visited_at", time)
                    cleanTitle?.let { put("title", it) }
                }
                d.update("history", row, "id = ?", arrayOf(latest.first.toString()))
            } else {
                val row = ContentValues().apply {
                    put("url", clean)
                    put("title", cleanTitle ?: clean)
                    put("visited_at", time)
                }
                d.insertOrThrow("history", null, row)
                d.execSQL("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY visited_at DESC, id DESC LIMIT $MAX_ROWS)")
            }
        }
    }

    override suspend fun delete(id: Long) {
        db.write("history") { it.delete("history", "id = ?", arrayOf(id.toString())) }
    }

    override suspend fun clear() {
        db.write("history") { it.delete("history", null, null) }
    }

    private companion object {
        const val MAX_ROWS = 1000
        val IGNORED = listOf("about:", "data:", "javascript:", "blob:")
    }
}
