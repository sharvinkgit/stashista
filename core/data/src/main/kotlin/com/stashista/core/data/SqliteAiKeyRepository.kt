package com.stashista.core.data

import android.content.ContentValues
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import com.stashista.core.model.AiKeyInfo
import com.stashista.core.model.AiKeyRepository
import com.stashista.core.model.Failure
import com.stashista.core.model.KeyState
import com.stashista.core.model.Outcome
import com.stashista.core.model.SecretPurpose
import com.stashista.core.model.SecretRead
import com.stashista.core.model.SecretStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * API keys (PLAN 4.5, SECURITY_PLAN 6). The key is sealed with [SecretPurpose.API_KEYS], bound to `api_keys/<secretId>/v1`.
 * Only the last 4 characters are kept in the clear. Nothing here logs a key or puts one in an exception or [toString].
 */
class SqliteAiKeyRepository(
    private val db: StashistaDatabase,
    private val secrets: SecretStore,
    private val now: () -> Long = System::currentTimeMillis,
    private val newSecretId: () -> String = { UUID.randomUUID().toString() },
) : AiKeyRepository {

    private class Row(val info: AiKeyInfo, val secretId: String, val secret: ByteArray) {
        override fun toString() = "Row(id=${info.id})" // never the sealed bytes
    }

    override fun observeAll(): Flow<List<AiKeyInfo>> =
        db.observe("api_keys", "api_key_rests") { d ->
            val t = now()
            d.rawQuery(
                """SELECT k.id, k.provider, k.nickname, k.last4, k.enabled, k.state, k.secret_id, k.secret,
                   (SELECT MAX(until) FROM api_key_rests r WHERE r.key_id = k.id AND r.until > ?)
                   FROM api_keys k ORDER BY k.sort_order, k.id""",
                arrayOf(t.toString()),
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val state = if (c.getString(5) == KeyState.NOT_WORKING.name) KeyState.NOT_WORKING else KeyState.OK
                        val info = AiKeyInfo(
                            c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getInt(4) != 0, state,
                            if (c.isNull(8)) null else c.getLong(8),
                        )
                        add(Row(info, c.getString(6), c.getBlob(7)))
                    }
                }
            }
        }.map { rows ->
            // A key that cannot be opened is shown as UNREADABLE; "try again later" keeps the stored state. Nothing is deleted.
            rows.map { row ->
                when (secrets.open(SecretPurpose.API_KEYS, place(row.secretId), row.secret)) {
                    SecretRead.Lost -> row.info.copy(state = KeyState.UNREADABLE)
                    else -> row.info
                }
            }
        }

    /** A blank key gives [Failure.EMPTY_NAME]; a key with spaces or line breaks, or under 12 characters, gives [Failure.INVALID_NAME] (J16). */
    override suspend fun add(provider: String, nickname: String, secret: String): Outcome<Long> {
        val key = secret.trim()
        if (key.isEmpty()) return Outcome.Failed(Failure.EMPTY_NAME)
        if (key.any(Char::isWhitespace) || key.length < MIN_KEY_LENGTH) return Outcome.Failed(Failure.INVALID_NAME) // last4 must not be the whole key
        val secretId = newSecretId()
        val sealed = when (val s = secrets.seal(SecretPurpose.API_KEYS, place(secretId), key)) {
            is Outcome.Failed -> return s
            is Outcome.Ok -> s.value
        }
        return try {
            Outcome.Ok(
                db.write("api_keys") { d ->
                    val row = ContentValues().apply {
                        put("provider", provider)
                        put("nickname", nickname.trim())
                        put("last4", key.takeLast(4))
                        put("secret_id", secretId)
                        put("secret", sealed)
                        put("sort_order", d.rawQuery("SELECT COALESCE(MAX(sort_order), -1) + 1 FROM api_keys", null).use { it.moveToFirst(); it.getLong(0) })
                        put("created_at", now())
                    }
                    d.insertOrThrow("api_keys", null, row)
                },
            )
        } catch (_: SQLiteFullException) {
            Outcome.Failed(Failure.STORAGE_FULL)
        } catch (_: SQLiteException) {
            Outcome.Failed(Failure.STORAGE)
        }
    }

    override suspend fun rename(id: Long, nickname: String) {
        db.write("api_keys") { it.update("api_keys", ContentValues().apply { put("nickname", nickname.trim()) }, "id = ?", arrayOf(id.toString())) }
    }

    override suspend fun setEnabled(id: Long, enabled: Boolean) {
        db.write("api_keys") { d ->
            val v = ContentValues().apply {
                put("enabled", if (enabled) 1 else 0)
                put("state", KeyState.OK.name) // switching a key on or off gives it a new chance
            }
            d.update("api_keys", v, "id = ?", arrayOf(id.toString()))
        }
    }

    override suspend fun reorder(ids: List<Long>) {
        db.write("api_keys") { d ->
            ids.forEachIndexed { i, id ->
                d.update("api_keys", ContentValues().apply { put("sort_order", i) }, "id = ?", arrayOf(id.toString()))
            }
        }
    }

    override suspend fun delete(id: Long) {
        db.write("api_keys", "api_key_rests") { it.delete("api_keys", "id = ?", arrayOf(id.toString())) }
    }

    override suspend fun usable(provider: String, model: String, now: Long): List<Long> = db.read { d ->
        d.rawQuery(
            """SELECT k.id FROM api_keys k WHERE k.provider = ? AND k.enabled = 1 AND k.state = 'OK'
               AND NOT EXISTS (SELECT 1 FROM api_key_rests r WHERE r.key_id = k.id AND r.model = ? AND r.until > ?)
               ORDER BY k.sort_order, k.id""",
            arrayOf(provider, model, now.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }
    }

    override suspend fun secret(id: Long): Outcome<String> {
        val row = db.read { d ->
            d.rawQuery("SELECT secret_id, secret FROM api_keys WHERE id = ?", arrayOf(id.toString())).use {
                if (it.moveToFirst()) it.getString(0) to it.getBlob(1) else null
            }
        } ?: return Outcome.Failed(Failure.NOT_FOUND)
        return when (val r = secrets.open(SecretPurpose.API_KEYS, place(row.first), row.second)) {
            SecretRead.TryAgain -> Outcome.Failed(Failure.SECRET_BUSY)
            SecretRead.Lost -> Outcome.Failed(Failure.SECRET_LOST)
            is SecretRead.Ok -> Outcome.Ok(r.plain)
        }
    }

    override suspend fun rest(id: Long, model: String, until: Long) {
        db.write("api_key_rests") { d ->
            // a key that was deleted meanwhile has no row to rest: the foreign key would refuse it
            if (d.rawQuery("SELECT 1 FROM api_keys WHERE id = ?", arrayOf(id.toString())).use { it.moveToFirst() }) {
                d.execSQL("INSERT OR REPLACE INTO api_key_rests(key_id, model, until) VALUES(?, ?, ?)", arrayOf<Any?>(id, model, until))
            }
        }
    }

    override suspend fun markNotWorking(id: Long) {
        db.write("api_keys") { d ->
            d.update("api_keys", ContentValues().apply { put("state", KeyState.NOT_WORKING.name) }, "id = ?", arrayOf(id.toString()))
        }
    }

    private companion object {
        const val MIN_KEY_LENGTH = 12
    }

    private fun place(secretId: String) = "api_keys/$secretId/v1"
}
