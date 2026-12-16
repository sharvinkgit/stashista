package com.stashista.core.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import com.stashista.core.model.Failure
import com.stashista.core.model.MyProfile
import com.stashista.core.model.Outcome
import com.stashista.core.model.ProfileRepository
import com.stashista.core.model.SavedProfile
import com.stashista.core.model.StagedImport
import com.stashista.core.model.TextSafety
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import java.io.IOException
import java.io.File
import java.security.SecureRandom

/**
 * My profiles and received snapshots (PLAN 4.5). A profile never owns a library link: deleting a profile removes only
 * its rows. Photo names are data from the database: a file is deleted only when it sits directly in [photosDir].
 */
class SqliteProfileRepository(
    private val db: StashistaDatabase,
    private val photosDir: () -> File,
    private val now: () -> Long = System::currentTimeMillis,
) : ProfileRepository {

    private val random = SecureRandom()

    override fun observeMine(): Flow<List<MyProfile>> = db.observe("my_profiles", "my_profile_links", "links") { d ->
        d.rawQuery("$MINE ORDER BY p.id", null).use { c -> generateSequence { if (c.moveToNext()) mine(c) else null }.toList() }
    }

    override suspend fun create(name: String, about: String, photoFile: String?): Outcome<Long> {
        val clean = TextSafety.clean(name, MAX_NAME)
        if (clean.isEmpty()) return Outcome.Failed(Failure.EMPTY_NAME)
        val aboutClean = TextSafety.clean(about, MAX_ABOUT)
        return guard {
            db.write<Outcome<Long>>("my_profiles") { d ->
                if (countOf(d, "my_profiles") >= MAX_PROFILES) return@write Outcome.Failed(Failure.PROFILE_LIMIT)
                val id = d.compileStatement("INSERT INTO my_profiles(share_id, name, about, photo_file, created_at) VALUES(?,?,?,?,?)").use {
                    it.bindString(1, newShareId())
                    it.bindString(2, clean)
                    it.bindString(3, aboutClean)
                    if (photoFile == null) it.bindNull(4) else it.bindString(4, photoFile)
                    it.bindLong(5, now())
                    it.executeInsert()
                }
                Outcome.Ok(id)
            }
        }
    }

    override suspend fun update(id: Long, name: String, about: String, photoFile: String?): Outcome<Unit> {
        val clean = TextSafety.clean(name, MAX_NAME)
        if (clean.isEmpty()) return Outcome.Failed(Failure.EMPTY_NAME)
        val aboutClean = TextSafety.clean(about, MAX_ABOUT)
        return guard {
            val old = db.write<Photo?>("my_profiles") { d ->
                val before = photoOf(d, "my_profiles", id) ?: return@write null
                d.compileStatement("UPDATE my_profiles SET name = ?, about = ?, photo_file = ? WHERE id = ?").use {
                    it.bindString(1, clean)
                    it.bindString(2, aboutClean)
                    if (photoFile == null) it.bindNull(3) else it.bindString(3, photoFile)
                    it.bindLong(4, id)
                    it.executeUpdateDelete()
                }
                before
            } ?: return@guard Outcome.Failed(Failure.NOT_FOUND)
            if (old.photo != null && old.photo != photoFile) deletePhoto(old.photo)
            Outcome.Ok(Unit)
        }
    }

    override suspend fun delete(id: Long) {
        val old = db.write("my_profiles", "my_profile_links") { d ->
            photoOf(d, "my_profiles", id).also { d.delete("my_profiles", "id = ?", arrayOf(id.toString())) }
        }
        old?.photo?.let { deletePhoto(it) }
    }

    override suspend fun addLinks(id: Long, linkIds: Collection<Long>) {
        val ids = linkIds.filter { it > 0 }.distinct()
        if (ids.isEmpty()) return
        db.write("my_profile_links") { d ->
            if (!exists(d, "my_profiles", id)) return@write
            val at = now()
            d.compileStatement("INSERT OR IGNORE INTO my_profile_links(profile_id, link_id, added_at) SELECT ?, id, ? FROM links WHERE id = ?").use {
                ids.forEach { linkId ->
                    it.bindLong(1, id)
                    it.bindLong(2, at)
                    it.bindLong(3, linkId)
                    it.executeUpdateDelete()
                }
            }
        }
    }

    override suspend fun removeLinks(id: Long, linkIds: Collection<Long>) {
        if (linkIds.isEmpty()) return
        db.write("my_profile_links") { d ->
            linkIds.inChunks { marks, args ->
                d.execSQL("DELETE FROM my_profile_links WHERE profile_id = ? AND link_id IN ($marks)", arrayOf<Any>(id, *args))
            }
        }
    }

    override fun observeSaved(): Flow<List<SavedProfile>> = db.observe("saved_profiles", "saved_links") { d ->
        d.rawQuery("$SAVED ORDER BY s.received_at DESC, s.id DESC", null).use { c -> generateSequence { if (c.moveToNext()) saved(c) else null }.toList() }
    }

    override suspend fun saveSnapshot(staged: StagedImport): Outcome<SavedProfile> {
        val p = staged.profile
        val folders = staged.folders()
        return guard {
            val id = db.write("saved_profiles", "saved_folders", "saved_links") { d ->
                val base = if (p.library) "${p.owner} library" else "${p.owner} ${p.name.orEmpty()}".trim()
                val title = freeTitle(d, base, p.date)
                val savedId = d.compileStatement(
                    "INSERT INTO saved_profiles(kind, share_id, owner_name, name, about, title, shared_on, received_at, photo_file) VALUES(?,?,?,?,?,?,?,?,NULL)",
                ).use {
                    it.bindString(1, if (p.library) "library" else "profile")
                    it.bindString(2, p.id)
                    it.bindString(3, p.owner)
                    if (p.name == null) it.bindNull(4) else it.bindString(4, p.name)
                    if (p.about == null) it.bindNull(5) else it.bindString(5, p.about)
                    it.bindString(6, title)
                    it.bindString(7, p.date)
                    it.bindLong(8, now())
                    it.executeInsert()
                }
                d.compileStatement("INSERT OR IGNORE INTO saved_folders(profile_id, path) VALUES(?,?)").use { s ->
                    folders.forEach { path ->
                        s.bindLong(1, savedId)
                        s.bindString(2, path)
                        s.executeInsert()
                    }
                }
                d.compileStatement(
                    "INSERT INTO saved_links(profile_id, url, title, description, category, folders, site_name, price_now, price_was, " +
                        "price_currency, sold_out, price_approx, creator_site, creator_handle, image_url) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                ).use { s ->
                    // The rows come from the local staging file: the collection ends without waiting on the network.
                    runBlocking {
                        staged.links().collect { l ->
                            s.clearBindings()
                            s.bindLong(1, savedId)
                            s.bindString(2, l.url)
                            s.bindString(3, l.title)
                            s.bindString(4, l.description)
                            s.bindString(5, l.category.name)
                            s.bindString(6, JSONArray(l.folders).toString())
                            l.siteName?.let { s.bindString(7, it) }
                            l.price?.now?.let { s.bindString(8, it) }
                            l.price?.was?.let { s.bindString(9, it) }
                            l.price?.currency?.let { s.bindString(10, it) }
                            s.bindLong(11, if (l.price?.sold == true) 1 else 0)
                            s.bindLong(12, if (l.price?.approx == true) 1 else 0)
                            l.creator?.let { s.bindString(13, it.site); s.bindString(14, it.handle) }
                            l.imageUrl?.let { s.bindString(15, it) }
                            s.executeInsert()
                        }
                    }
                }
                savedId
            }
            val row = saved(id) ?: return@guard Outcome.Failed(Failure.STORAGE)
            Outcome.Ok(row)
        }
    }

    override suspend fun deleteSaved(id: Long) {
        val old = db.write("saved_profiles", "saved_folders", "saved_links") { d ->
            photoOf(d, "saved_profiles", id).also { d.delete("saved_profiles", "id = ?", arrayOf(id.toString())) }
        }
        old?.photo?.let { deletePhoto(it) }
    }

    override suspend fun mine(id: Long): MyProfile? = db.read { d ->
        d.rawQuery("$MINE WHERE p.id = ?", arrayOf(id.toString())).use { if (it.moveToFirst()) mine(it) else null }
    }

    override suspend fun saved(id: Long): SavedProfile? = db.read { d ->
        d.rawQuery("$SAVED WHERE s.id = ?", arrayOf(id.toString())).use { if (it.moveToFirst()) saved(it) else null }
    }

    override suspend fun linkIds(id: Long): List<Long> = db.read { d ->
        d.rawQuery(
            "SELECT l.id FROM my_profile_links pl JOIN links l ON l.id = pl.link_id WHERE pl.profile_id = ? ORDER BY l.created_at DESC, l.id DESC",
            arrayOf(id.toString()),
        ).use { c -> generateSequence { if (c.moveToNext()) c.getLong(0) else null }.toList() }
    }

    override suspend fun setSavedPhoto(id: Long, photoFile: String?) {
        val old = db.write("saved_profiles") { d ->
            photoOf(d, "saved_profiles", id).also {
                d.compileStatement("UPDATE saved_profiles SET photo_file = ? WHERE id = ?").use { s ->
                    if (photoFile == null) s.bindNull(1) else s.bindString(1, photoFile)
                    s.bindLong(2, id)
                    s.executeUpdateDelete()
                }
            }
        }
        if (old?.photo != null && old.photo != photoFile) deletePhoto(old.photo)
    }

    // ---- helpers ----

    private class Photo(val photo: String?)

    private fun photoOf(d: SQLiteDatabase, table: String, id: Long): Photo? =
        d.rawQuery("SELECT photo_file FROM $table WHERE id = ?", arrayOf(id.toString())).use {
            if (it.moveToFirst()) Photo(if (it.isNull(0)) null else it.getString(0)) else null
        }

    private fun exists(d: SQLiteDatabase, table: String, id: Long): Boolean =
        d.rawQuery("SELECT 1 FROM $table WHERE id = ?", arrayOf(id.toString())).use { it.moveToFirst() }

    private fun countOf(d: SQLiteDatabase, table: String): Long =
        d.rawQuery("SELECT COUNT(*) FROM $table", null).use { it.moveToFirst(); it.getLong(0) }

    private fun freeTitle(d: SQLiteDatabase, base: String, date: String): String {
        fun taken(t: String) = d.rawQuery("SELECT 1 FROM saved_profiles WHERE title = ?", arrayOf(t)).use { it.moveToFirst() }
        if (!taken(base)) return base
        val dated = "$base $date"
        if (!taken(dated)) return dated
        var n = 2
        while (taken("$dated ($n)")) n++
        return "$dated ($n)"
    }

    private fun newShareId(): String = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }

    /** Deletes [name] only when it is a plain file name inside the photo folder; a stored name is data, not a path. */
    private suspend fun deletePhoto(name: String) = withContext(Dispatchers.IO) {
        if (name.isBlank() || File(name).isAbsolute) return@withContext
        val dir = photosDir().canonicalFile
        val file = File(dir, name).canonicalFile
        if (file.parentFile == dir) file.delete()
        Unit
    }

    private inline fun <T> guard(block: () -> Outcome<T>): Outcome<T> = try {
        block()
    } catch (e: SQLiteFullException) {
        Outcome.Failed(Failure.STORAGE_FULL)
    } catch (e: SQLiteException) {
        Outcome.Failed(Failure.STORAGE)
    } catch (e: IOException) { // the staging file could not be read
        Outcome.Failed(Failure.STORAGE)
    } catch (e: JSONException) {
        Outcome.Failed(Failure.STORAGE)
    }

    private fun mine(c: Cursor) =
        MyProfile(c.getLong(0), c.getString(1), c.getString(2), if (c.isNull(3)) null else c.getString(3), c.getInt(5), c.getString(4))

    private fun saved(c: Cursor) = SavedProfile(
        id = c.getLong(0), title = c.getString(1), ownerName = c.getString(2), sharedOn = c.getString(3),
        photoFile = if (c.isNull(4)) null else c.getString(4), linkCount = c.getInt(5), shareId = c.getString(6),
        library = c.getString(7) == "library", name = if (c.isNull(8)) null else c.getString(8), about = if (c.isNull(9)) null else c.getString(9),
    )

    private companion object {
        const val MAX_PROFILES = 3
        const val MAX_NAME = 60
        const val MAX_ABOUT = 300
        const val MINE = "SELECT p.id, p.name, p.about, p.photo_file, p.share_id, " +
            "(SELECT COUNT(*) FROM my_profile_links pl JOIN links l ON l.id = pl.link_id WHERE pl.profile_id = p.id) FROM my_profiles p"
        const val SAVED = "SELECT s.id, s.title, s.owner_name, s.shared_on, s.photo_file, " +
            "(SELECT COUNT(*) FROM saved_links k WHERE k.profile_id = s.id), s.share_id, s.kind, s.name, s.about FROM saved_profiles s"
    }
}
