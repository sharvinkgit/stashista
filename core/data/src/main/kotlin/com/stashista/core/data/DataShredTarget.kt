package com.stashista.core.data

import android.database.sqlite.SQLiteDatabase
import com.stashista.core.model.ShredPart
import com.stashista.core.model.ShredTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * What :core:data owns, for a shred (SECURITY_PLAN 6.4). [stop] closes the write gate, [erase] deletes rows, kept files
 * and profile pictures and rewrites the database file, [resume] opens the gate. Safe to run twice.
 *
 * Not here: Keystore keys (`ShredService`), picture cache, WebView, share and import files (their owners).
 * The user's own name and picture stay unless every part is chosen.
 */
class DataShredTarget(
    private val db: StashistaDatabase,
    private val files: AppFileKeeper,
    private val photosDir: () -> File,
    private val deleted: DeletedKeys = DeletedKeys(),
) : ShredTarget {

    override val parts: Set<ShredPart> =
        setOf(ShredPart.LINKS, ShredPart.PROFILES, ShredPart.API_KEYS, ShredPart.PERSONAL_DETAILS, ShredPart.HISTORY)

    override suspend fun stop() = db.refuseWrites()

    override suspend fun resume() = db.openWrites()

    /** Throws if something could not be removed. */
    override suspend fun erase(parts: Set<ShredPart>) {
        val everything = parts.containsAll(ShredPart.entries)
        val tables = if (everything) {
            SqliteBackupContent.TABLES.toList()
        } else {
            parts.flatMap { TABLES[it].orEmpty() }
        }
        if (tables.isEmpty()) return
        val keys = HashSet<String>()
        var keptPhoto: String? = null
        db.writeThroughGate(*tables.toTypedArray(), "link_tags", "my_profile_links") { d ->
            keys.clear()
            // Android builds SQLite this way, but a phone maker can change it, so it is set and checked.
            d.rawQuery("PRAGMA secure_delete=ON", null).use { check(it.moveToFirst() && it.getInt(0) == 1) { "secure_delete is off" } }
            if (ShredPart.LINKS in parts) {
                d.rawQuery("SELECT canonical_key FROM links", null).use { c -> while (c.moveToNext()) keys += c.getString(0) }
            }
            keptPhoto = if (everything) null else ownPhoto(d)
            tables.forEach { d.delete(it, null, null) }
            // The fixed folders hold nothing of the user's and the app expects them.
            if (ShredPart.LINKS in parts && !everything) FolderSql.seedDefaults(d, System.currentTimeMillis())
        }
        deleted.announce(keys)
        var complete = true
        if (ShredPart.LINKS in parts) complete = files.deleteAll()
        if (ShredPart.PROFILES in parts) {
            complete = withContext(Dispatchers.IO) {
                photosDir().listFiles().orEmpty().filter { it.name != keptPhoto }.all { it.delete() }
            } && complete
        }
        complete = db.compact() && complete
        check(complete) { "something could not be erased" }
    }

    private fun ownPhoto(d: SQLiteDatabase): String? =
        d.rawQuery("SELECT value FROM settings WHERE name = 'photo_file'", null).use { if (it.moveToFirst()) it.getString(0) else null }

    private companion object {
        /** Tags, cart, order, waiting AI work and collection entries go with their links; creator sites with their creators. */
        val TABLES = mapOf(
            ShredPart.LINKS to listOf(
                "links", "removed_links", "folders", "pending", "creators", "creator_matches", "creator_sites", "site_prices",
                "site_checks", "ai_cache", "ai_queue",
            ),
            ShredPart.PROFILES to listOf("my_profiles", "saved_profiles", "saved_folders", "saved_links"),
            ShredPart.API_KEYS to listOf("api_keys", "api_key_rests", "ai_models"),
            ShredPart.PERSONAL_DETAILS to listOf("personal_details"),
            ShredPart.HISTORY to listOf("history"),
        )
    }
}
