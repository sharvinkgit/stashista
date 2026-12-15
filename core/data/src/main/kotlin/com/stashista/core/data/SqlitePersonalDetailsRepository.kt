package com.stashista.core.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import com.stashista.core.model.Failure
import com.stashista.core.model.FieldType
import com.stashista.core.model.Outcome
import com.stashista.core.model.PersonalDetails
import com.stashista.core.model.PersonalDetailsRepository
import com.stashista.core.model.PersonalField
import com.stashista.core.model.SecretPurpose
import com.stashista.core.model.SecretRead
import com.stashista.core.model.SecretStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID

/** The secret store said "try again later" while details were read. The flow ends and no row is touched; screens show Retry. */
class SecretBusyException : RuntimeException("The secret store is busy") {
    val reason: Failure = Failure.SECRET_BUSY
}

/**
 * Personal details (PLAN 4.4, SECURITY_PLAN 6.1). Label, value and type are sealed together, bound to
 * `personal_details/<secret_id>/v1`. Sealing suspends, so it happens before the write transaction. A row that cannot be opened
 * (lost key, damaged) is counted and kept. Nothing is deleted because of an error.
 */
class SqlitePersonalDetailsRepository(
    private val db: StashistaDatabase,
    private val secrets: SecretStore,
    private val newSecretId: () -> String = { UUID.randomUUID().toString() },
) : PersonalDetailsRepository {

    private class Row(val id: Long, val secretId: String, val secret: ByteArray)

    override fun observe(): Flow<PersonalDetails> =
        db.observe("personal_details") { d ->
            d.rawQuery("SELECT id, secret_id, secret FROM personal_details ORDER BY sort_order, id", null).use { c ->
                buildList { while (c.moveToNext()) add(Row(c.getLong(0), c.getString(1), c.getBlob(2))) }
            }
        }.map { rows ->
            val fields = ArrayList<PersonalField>(rows.size)
            var unreadable = 0
            for (row in rows) {
                when (val read = secrets.open(SecretPurpose.PERSONAL_DETAILS, place(row.secretId), row.secret)) {
                    SecretRead.TryAgain -> throw SecretBusyException()
                    SecretRead.Lost -> unreadable++
                    is SecretRead.Ok -> decode(row.id, read.plain)?.let(fields::add) ?: run { unreadable++ }
                }
            }
            PersonalDetails(fields, unreadable)
        }.distinctUntilChanged()

    /** A new row, or a change of [PersonalField.id]. If that row was deleted meanwhile it is added again with the same ID (PARITY L08). */
    override suspend fun save(field: PersonalField): Outcome<Long> {
        val known = if (field.id > 0) db.read { d -> secretIdOf(d, field.id) } else null
        val secretId = known ?: newSecretId()
        val plain = JSONObject().put("label", field.label.trim()).put("value", field.value).put("type", field.type.name).toString()
        val sealed = when (val s = secrets.seal(SecretPurpose.PERSONAL_DETAILS, place(secretId), plain)) {
            is Outcome.Failed -> return s
            is Outcome.Ok -> s.value
        }
        return try {
            Outcome.Ok(
                db.write("personal_details") { d ->
                    val row = ContentValues().apply { put("secret", sealed) }
                    if (field.id > 0 && d.update("personal_details", row, "id = ?", arrayOf(field.id.toString())) > 0) return@write field.id
                    row.put("secret_id", secretId)
                    row.put("sort_order", d.rawQuery("SELECT COALESCE(MAX(sort_order), -1) + 1 FROM personal_details", null).use { it.moveToFirst(); it.getLong(0) })
                    if (field.id > 0) row.put("id", field.id)
                    d.insertOrThrow("personal_details", null, row)
                },
            )
        } catch (_: SQLiteFullException) {
            Outcome.Failed(Failure.STORAGE_FULL)
        } catch (_: SQLiteException) {
            Outcome.Failed(Failure.STORAGE)
        }
    }

    override suspend fun delete(id: Long) {
        db.write("personal_details") { it.delete("personal_details", "id = ?", arrayOf(id.toString())) }
    }

    private fun place(secretId: String) = "personal_details/$secretId/v1"

    private fun secretIdOf(d: SQLiteDatabase, id: Long): String? =
        d.rawQuery("SELECT secret_id FROM personal_details WHERE id = ?", arrayOf(id.toString())).use { if (it.moveToFirst()) it.getString(0) else null }

    private fun decode(id: Long, plain: String): PersonalField? = try {
        val o = JSONObject(plain)
        PersonalField(id, o.getString("label"), o.getString("value"), FieldType.fromName(o.optString("type")))
    } catch (_: JSONException) {
        null
    }
}
