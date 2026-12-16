package com.stashista.core.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.stashista.core.model.RangeSource
import com.stashista.core.model.SitePriceRange
import com.stashista.core.model.SitePriceRepository
import kotlinx.coroutines.flow.Flow

/**
 * Shop price ranges (PLAN 4.4, PARITY G13). A range is fresh for 7 days (AI answers 30). After a failed check the shop waits
 * 1, 2, 4, then 7 days; a stored range ends the waiting. Domains are kept lower case without "www.".
 */
class SqliteSitePriceRepository(private val db: StashistaDatabase) : SitePriceRepository {

    override fun observeAll(): Flow<Map<String, SitePriceRange>> = db.observe("site_prices") { d ->
        d.rawQuery("SELECT domain, min_price, max_price, currency, source, approximate, updated_at FROM site_prices ORDER BY domain", null).use { c ->
            buildMap {
                while (c.moveToNext()) {
                    put(
                        c.getString(0),
                        SitePriceRange(
                            domain = c.getString(0), min = c.getDouble(1), max = c.getDouble(2), currency = c.getString(3),
                            source = RangeSource.entries.firstOrNull { it.name == c.getString(4) } ?: RangeSource.LOCAL,
                            approximate = c.getInt(5) != 0, updatedAt = c.getLong(6),
                        ),
                    )
                }
            }
        }
    }

    /** A reversed range is stored the right way round. */
    override suspend fun put(range: SitePriceRange) {
        val key = keyOf(range.domain)
        if (key.isEmpty()) return
        db.write("site_prices", "site_checks") { d ->
            val row = ContentValues().apply {
                put("domain", key)
                put("min_price", minOf(range.min, range.max))
                put("max_price", maxOf(range.min, range.max))
                put("currency", range.currency)
                put("source", range.source.name)
                put("approximate", if (range.approximate) 1 else 0)
                put("updated_at", range.updatedAt)
            }
            d.insertWithOnConflict("site_prices", null, row, SQLiteDatabase.CONFLICT_REPLACE)
            d.execSQL("UPDATE site_checks SET failures = 0, last_failed_at = NULL WHERE domain = ?", arrayOf<Any>(key))
        }
    }

    override suspend fun isDue(domain: String, now: Long): Boolean {
        val key = keyOf(domain)
        return db.read { d ->
            val range = d.rawQuery("SELECT source, updated_at FROM site_prices WHERE domain = ?", arrayOf(key)).use {
                if (it.moveToFirst()) it.getString(0) to it.getLong(1) else null
            }
            if (range != null) {
                val days = if (range.first == RangeSource.AI.name) AI_DAYS else FRESH_DAYS
                if (now < range.second + days * DAY) return@read false
            }
            val failed = d.rawQuery("SELECT failures, last_failed_at FROM site_checks WHERE domain = ?", arrayOf(key)).use {
                if (it.moveToFirst() && !it.isNull(1)) it.getInt(0) to it.getLong(1) else null
            }
            failed == null || failed.first <= 0 || now >= failed.second + WAIT_DAYS[minOf(failed.first, WAIT_DAYS.size) - 1] * DAY
        }
    }

    // shortcut: not built yet, so AI is never asked for a shop range; P4-13a implements it before P4-13b uses it.
    override suspend fun tryReserveAiCheck(domain: String, now: Long, dayStart: Long, dailyLimit: Int): Boolean = false

    override suspend fun recordFailure(domain: String, now: Long) {
        val key = keyOf(domain)
        if (key.isEmpty()) return
        db.write("site_checks") { d ->
            d.execSQL("INSERT OR IGNORE INTO site_checks(domain) VALUES (?)", arrayOf<Any>(key))
            d.execSQL("UPDATE site_checks SET failures = failures + 1, last_failed_at = ? WHERE domain = ?", arrayOf<Any>(now, key))
        }
    }

    private fun keyOf(domain: String) = domain.trim().lowercase().removePrefix("www.")

    private companion object {
        val WAIT_DAYS = listOf(1L, 2L, 4L, 7L)
        const val FRESH_DAYS = 7L
        const val AI_DAYS = 30L
        const val DAY = 24 * 60 * 60 * 1000L
    }
}
