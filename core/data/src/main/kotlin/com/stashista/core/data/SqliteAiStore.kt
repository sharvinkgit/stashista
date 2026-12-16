package com.stashista.core.data

import android.content.ContentValues
import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiStore
import com.stashista.core.model.ModelList
import com.stashista.core.model.QueuedAi
import kotlinx.coroutines.flow.Flow

/** Cache, daily counters, model lists and the queue of links waiting for AI (PLAN 4.5). Holds no keys. */
class SqliteAiStore(
    private val db: StashistaDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) : AiStore {

    override suspend fun cached(key: String, job: AiJob, promptVersion: Int, models: List<String>): String? {
        if (models.isEmpty()) return null
        val marks = models.joinToString(",") { "?" }
        return db.read { d ->
            d.rawQuery(
                "SELECT answer FROM ai_cache WHERE canonical_key = ? AND job = ? AND prompt_version = ? AND model IN ($marks) ORDER BY created_at DESC LIMIT 1",
                arrayOf(key, job.name, promptVersion.toString()) + models,
            ).use { if (it.moveToFirst()) it.getString(0) else null }
        }
    }

    override suspend fun putCached(key: String, job: AiJob, promptVersion: Int, model: String, answer: String) {
        val t = now()
        db.write("ai_cache") { d ->
            d.execSQL(
                "INSERT OR REPLACE INTO ai_cache(canonical_key, job, prompt_version, model, answer, created_at) VALUES(?,?,?,?,?,?)",
                arrayOf<Any?>(key, job.name, promptVersion, model, answer, t),
            )
            d.execSQL("DELETE FROM ai_cache WHERE rowid IN (SELECT rowid FROM ai_cache ORDER BY created_at DESC LIMIT -1 OFFSET $CACHE_LIMIT)")
        }
    }

    override suspend fun tryUseRequest(day: String, provider: String, limit: Int): Boolean =
        db.write("ai_usage") { d ->
            d.execSQL("INSERT OR IGNORE INTO ai_usage(day, provider) VALUES(?, ?)", arrayOf<Any?>(day, provider))
            val used = d.rawQuery("SELECT requests FROM ai_usage WHERE day = ? AND provider = ?", arrayOf(day, provider)).use { it.moveToFirst(); it.getInt(0) }
            if (used >= limit) {
                false
            } else {
                d.execSQL("UPDATE ai_usage SET requests = requests + 1 WHERE day = ? AND provider = ?", arrayOf<Any?>(day, provider))
                true
            }
        }

    override suspend fun addTokens(day: String, provider: String, tokens: Int) {
        db.write("ai_usage") { d ->
            d.execSQL("INSERT OR IGNORE INTO ai_usage(day, provider) VALUES(?, ?)", arrayOf<Any?>(day, provider))
            d.execSQL("UPDATE ai_usage SET tokens = tokens + ? WHERE day = ? AND provider = ?", arrayOf<Any?>(tokens, day, provider))
        }
    }

    override fun observeRequests(day: String): Flow<Int> =
        db.observe("ai_usage") { d ->
            d.rawQuery("SELECT COALESCE(SUM(requests), 0) FROM ai_usage WHERE day = ?", arrayOf(day)).use { it.moveToFirst(); it.getInt(0) }
        }

    override suspend fun models(provider: String): ModelList? = db.read { d ->
        d.rawQuery("SELECT models, checked_at FROM ai_models WHERE provider = ?", arrayOf(provider)).use {
            if (it.moveToFirst()) ModelList(it.getString(0).split('\n').filter(String::isNotEmpty), it.getLong(1)) else null
        }
    }

    override suspend fun putModels(provider: String, list: ModelList) {
        db.write("ai_models") { d ->
            d.execSQL("INSERT OR REPLACE INTO ai_models(provider, models, checked_at) VALUES(?,?,?)", arrayOf<Any?>(provider, list.models.joinToString("\n"), list.checkedAt))
        }
    }

    override suspend fun enqueue(item: AiItem, job: AiJob) {
        val t = now()
        db.write("ai_queue") { d ->
            // a link deleted meanwhile has nothing to queue: the foreign key would refuse it
            if (!d.rawQuery("SELECT 1 FROM links WHERE id = ?", arrayOf(item.linkId.toString())).use { it.moveToFirst() }) return@write
            // A link already waiting keeps its place and its attempts; only its text is refreshed.
            val updated = d.update("ai_queue", ContentValues().apply { put("input", AiQueueCodec.encode(item)) }, "link_id = ? AND job = ?", arrayOf(item.linkId.toString(), job.name))
            if (updated == 0) {
                d.insertOrThrow(
                    "ai_queue", null,
                    ContentValues().apply {
                        put("link_id", item.linkId); put("job", job.name); put("input", AiQueueCodec.encode(item)); put("added_at", t)
                    },
                )
            }
        }
    }

    override suspend fun nextBatch(job: AiJob, limit: Int, now: Long): List<QueuedAi> = db.read { d ->
        d.rawQuery(
            "SELECT input, attempts FROM ai_queue WHERE job = ? AND not_before <= ? ORDER BY added_at, link_id LIMIT ?",
            arrayOf(job.name, now.toString(), limit.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(QueuedAi(AiQueueCodec.decode(c.getString(0)), job, c.getInt(1))) } }
    }

    override suspend fun finish(linkIds: Collection<Long>, job: AiJob) {
        if (linkIds.isEmpty()) return
        db.write("ai_queue") { d -> linkIds.forEach { d.delete("ai_queue", "link_id = ? AND job = ?", arrayOf(it.toString(), job.name)) } }
    }

    override suspend fun retryAfter(linkIds: Collection<Long>, job: AiJob, until: Long, countsAsAttempt: Boolean) {
        if (linkIds.isEmpty()) return
        val bump = if (countsAsAttempt) 1 else 0
        db.write("ai_queue") { d ->
            linkIds.forEach {
                d.execSQL("UPDATE ai_queue SET not_before = ?, attempts = attempts + ? WHERE link_id = ? AND job = ?", arrayOf<Any?>(until, bump, it, job.name))
            }
        }
    }

    override suspend fun wake(job: AiJob, now: Long) {
        db.write("ai_queue") { d -> d.execSQL("UPDATE ai_queue SET not_before = ? WHERE job = ? AND not_before > ?", arrayOf<Any?>(now, job.name, now)) }
    }

    override suspend fun nextDue(): Long? = db.read { d ->
        d.rawQuery("SELECT MIN(not_before) FROM ai_queue", null).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
    }

    private companion object {
        const val CACHE_LIMIT = 10_000
    }
}
