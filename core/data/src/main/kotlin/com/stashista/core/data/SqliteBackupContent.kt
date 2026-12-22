package com.stashista.core.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.util.Base64
import com.stashista.core.data.BackupFormat.Record
import com.stashista.core.data.BackupFormat.fail
import com.stashista.core.model.BackupContent
import com.stashista.core.model.BackupContentException
import com.stashista.core.model.BackupError
import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.DataCounts
import com.stashista.core.model.FileKeeper
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.ItemAddress
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.LinkMerge
import com.stashista.core.model.LinkTag
import com.stashista.core.model.Outcome
import com.stashista.core.model.SecretPurpose
import com.stashista.core.model.SecretRead
import com.stashista.core.model.SecretStore
import com.stashista.core.model.TextSafety
import com.stashista.core.model.UrlSafety
import com.stashista.core.model.UrlUtils
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlin.coroutines.CoroutineContext

/**
 * What a backup holds (SECURITY_PLAN 5), in [BackupFormat]. The plain text has the user's own AI keys and personal
 * details in it, so it must only ever go into the encryption of `BackupService`, never to disk. Built-in AI keys are not
 * in the database and so never in a backup. Kept files are not in it either: their rows are.
 *
 * Writes wait while any of the four runs. After [read] or [replace] the caller starts the save queue again if rows wait.
 */
class SqliteBackupContent(
    private val db: StashistaDatabase,
    private val secrets: SecretStore,
    private val files: FileKeeper,
    private val photosDir: () -> File,
    private val deleted: DeletedKeys = DeletedKeys(),
    private val now: () -> Long = System::currentTimeMillis,
) : BackupContent {

    private enum class Mode { COUNT, MERGE, REPLACE }

    override suspend fun write(out: OutputStream): DataCounts = guard {
        db.holdWrites {
            val personal = personalRows()
            val keys = keyRows()
            val context = currentCoroutineContext()
            db.writeThroughGate { d -> export(d, BackupFormat.Writer(out), personal, keys, context) }
        }
    }

    override suspend fun count(input: InputStream): DataCounts = guard { restore(input, Mode.COUNT) }
    override suspend fun read(input: InputStream): DataCounts = guard { restore(input, Mode.MERGE) }
    override suspend fun replace(input: InputStream): DataCounts = guard { restore(input, Mode.REPLACE) }

    private suspend fun <T> guard(block: suspend () -> T): T = try {
        block()
    } catch (e: SQLiteException) {
        throw BackupContentException(BackupError.STORAGE)
    } catch (e: JSONException) {
        throw BackupContentException(BackupError.DAMAGED)
    }

    // ---- secrets ----

    /** The stored personal details as records. A row nobody can read any more is left out. */
    private suspend fun personalRows(): List<JSONObject> = sealedRows(
        "SELECT secret_id, secret, sort_order FROM personal_details ORDER BY sort_order, id",
        SecretPurpose.PERSONAL_DETAILS, "personal_details",
    ) { row, plain ->
        try {
            val o = JSONObject(plain)
            row.put("label", o.getString("label")).put("value", o.getString("value")).put("type", o.optString("type"))
        } catch (e: JSONException) {
            null
        }
    }

    private suspend fun keyRows(): List<JSONObject> = sealedRows(
        "SELECT secret_id, secret, provider, nickname, enabled, sort_order, state, created_at FROM api_keys ORDER BY sort_order, id",
        SecretPurpose.API_KEYS, "api_keys",
    ) { row, plain -> row.put("secret", plain) }

    /**
     * [sql] selects the secret ID, the sealed value and then the plain columns. A value that is lost for good is left out.
     * "Try again" stops the whole job: going on would drop a good key from the backup.
     */
    private suspend fun sealedRows(
        sql: String,
        purpose: SecretPurpose,
        table: String,
        record: (JSONObject, String) -> JSONObject?,
    ): List<JSONObject> {
        class Sealed(val id: String, val bytes: ByteArray, val row: JSONObject)
        val rows = db.read { d ->
            d.rawQuery(sql, null).use { c ->
                buildList { while (c.moveToNext()) add(Sealed(c.getString(0), c.getBlob(1), row(c, from = 2))) }
            }
        }
        return rows.mapNotNull {
            when (val read = secrets.open(purpose, "$table/${it.id}/v1", it.bytes)) {
                is SecretRead.Ok -> record(it.row, read.plain)
                SecretRead.Lost -> null
                SecretRead.TryAgain -> fail(BackupError.STORAGE)
            }
        }
    }

    // ---- export ----

    private fun export(
        d: SQLiteDatabase,
        out: BackupFormat.Writer,
        personal: List<JSONObject>,
        keys: List<JSONObject>,
        context: CoroutineContext,
    ): DataCounts {
        out.header()
        personal.forEach { out.row("personal_details", it) }
        keys.forEach { out.row("api_keys", it) }

        fun table(name: String, sql: String, photo: Boolean = false): Int {
            var n = 0
            d.rawQuery(sql, null).use { c ->
                while (c.moveToNext()) {
                    context.ensureActive()
                    val row = row(c)
                    if (photo) row.remove("photo_file")?.let { file -> photoText(file as String)?.let { row.put("photo", it) } }
                    out.row(name, row)
                    n++
                }
            }
            return n
        }

        fun plain(name: String, order: String, where: String = "1", photo: Boolean = false): Int {
            val columns = BackupFormat.TABLES.getValue(name).keys.map { if (it == "photo") "photo_file" else it }
            return table(name, "SELECT ${columns.joinToString()} FROM $name WHERE $where ORDER BY $order", photo)
        }

        val names = SqliteSettingsRepository.IN_BACKUP.joinToString { "'$it'" }
        d.rawQuery("SELECT name, value FROM settings WHERE name IN ($names) ORDER BY name", null).use { c ->
            while (c.moveToNext()) {
                val row = row(c)
                if (c.getString(0) == PHOTO_SETTING) photoText(c.getString(1))?.let { row.put("photo", it) }
                out.row("settings", row)
            }
        }
        // Parents before their folders, so each keeps its own origin and date.
        val folders = plain("folders", "length(path), id")
        plain("creators", "id")
        plain("creator_matches", "a_id, b_id")
        plain("creator_sites", "id")
        plain("site_prices", "domain")

        val ids = d.rawQuery("SELECT id FROM links ORDER BY id", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }
        ids.chunked(500).forEach { chunk ->
            context.ensureActive()
            LinkSql.byIds(d, chunk).sortedBy { it.id }.forEach { out.row(BackupFormat.LINK, JSONObject(RemovedSql.encode(it))) }
        }

        val profiles = plain("my_profiles", "id", photo = true)
        plain("my_profile_links", "profile_id, added_at, link_id")

        d.rawQuery("SELECT link, removed_at, profiles FROM removed_links ORDER BY removed_at, id", null).use { c ->
            while (c.moveToNext()) {
                context.ensureActive()
                // A row the app itself cannot read is not shown either; it does not stop the backup.
                val row = try {
                    JSONObject().put("link", JSONObject(c.getString(0))).put("removed_at", c.getLong(1)).put("profiles", JSONArray(c.getString(2)))
                } catch (e: JSONException) {
                    continue
                }
                out.row("removed_links", row)
            }
        }

        val savedProfiles = plain("saved_profiles", "id", photo = true)
        plain("saved_folders", "profile_id, path")
        plain("saved_links", "id")
        val history = plain("history", "visited_at, id")
        val waiting = plain("pending", "added_at, id")
        out.end()
        return DataCounts(ids.size, folders, profiles, savedProfiles, personal.size, keys.size, history, waiting)
    }

    private fun row(c: Cursor, from: Int = 0): JSONObject {
        val o = JSONObject()
        for (i in from until c.columnCount) {
            when (c.getType(i)) {
                Cursor.FIELD_TYPE_INTEGER -> o.put(c.getColumnName(i), c.getLong(i))
                Cursor.FIELD_TYPE_FLOAT -> o.put(c.getColumnName(i), c.getDouble(i))
                Cursor.FIELD_TYPE_STRING -> o.put(c.getColumnName(i), c.getString(i))
            }
        }
        return o
    }

    // ---- photos ----

    /** Only a plain file name directly in the photo folder is ever read or deleted: a stored name is data, not a path. */
    private fun photo(name: String): File? {
        if (name.isBlank() || File(name).isAbsolute) return null
        val dir = photosDir().canonicalFile
        return File(dir, name).canonicalFile.takeIf { it.parentFile == dir }
    }

    private fun photoText(name: String): String? = photo(name)?.takeIf { it.isFile && it.length() in 1..MAX_PHOTO }?.let {
        try {
            Base64.encodeToString(it.readBytes(), Base64.NO_WRAP)
        } catch (e: IOException) {
            null
        }
    }

    // ---- restore ----

    private class Secrets(val personal: List<ContentValues>, val keys: List<ContentValues>)

    /** Carries the counts out of a dry run; the exception rolls its transaction back. */
    private class DryRun(val counts: DataCounts) : RuntimeException()

    private suspend fun restore(input: InputStream, mode: Mode): DataCounts = db.holdWrites {
        val reader = BackupFormat.Reader(input)
        reader.header()
        var record = reader.next()
        val personal = ArrayList<JSONObject>()
        val keys = ArrayList<JSONObject>()
        while (record != null && (record.type == "personal_details" || record.type == "api_keys")) {
            (if (record.type == "api_keys") keys else personal).add(record.o)
            record = reader.next()
        }
        val sealed = seal(personal, keys, mode)
        val context = currentCoroutineContext()
        val job = Restore(mode, context)
        withContext(NonCancellable) {
            try {
                val counts = db.writeThroughGate(*TABLES) { d -> job.run(d, reader, record, sealed).also { if (mode == Mode.COUNT) throw DryRun(it) } }
                deleted.announce(job.goneKeys)
                job.oldPhotos.forEach { photo(it)?.delete() }
                job.oldFiles.forEach { files.delete(it.removePrefix(KEPT)) }
                counts
            } catch (e: DryRun) {
                e.counts
            } catch (e: Throwable) {
                job.newPhotos.forEach { it.delete() }
                throw e
            }
        }
    }

    /** Seals what will be added, before the transaction. A merge skips a key or a detail that is already here. */
    private suspend fun seal(personal: List<JSONObject>, keys: List<JSONObject>, mode: Mode): Secrets {
        fun detailKey(o: JSONObject) = o.getString("label").trim().lowercase() + "\u0000" + o.getString("value").trim()
        fun keyKey(o: JSONObject) = o.getString("provider") + "\u0000" + o.getString("secret").trim()
        val knownDetails = HashSet<String>()
        val knownKeys = HashSet<String>()
        if (mode != Mode.REPLACE) {
            personalRows().mapTo(knownDetails, ::detailKey)
            keyRows().mapTo(knownKeys, ::keyKey)
        }

        suspend fun sealed(purpose: SecretPurpose, table: String, plain: String): ContentValues {
            val id = UUID.randomUUID().toString()
            val bytes = if (mode == Mode.COUNT) {
                ByteArray(1) // rolled back with the dry run
            } else {
                when (val s = secrets.seal(purpose, "$table/$id/v1", plain)) {
                    is Outcome.Ok -> s.value
                    is Outcome.Failed -> fail(BackupError.STORAGE)
                }
            }
            return ContentValues().apply { put("secret_id", id); put("secret", bytes) }
        }

        val details = personal.filter { (it.getString("label").isNotBlank() || it.getString("value").isNotBlank()) && knownDetails.add(detailKey(it)) }
            .map { o ->
                val plain = JSONObject().put("label", o.getString("label").trim()).put("value", o.getString("value")).put("type", o.getString("type"))
                sealed(SecretPurpose.PERSONAL_DETAILS, "personal_details", plain.toString()).apply { put("sort_order", o.getLong("sort_order")) }
            }
        val added = keys.filter {
            val key = it.getString("secret").trim()
            key.length in 12..500 && key.none(Char::isWhitespace) && it.getString("provider").length <= 50 && knownKeys.add(keyKey(it))
        }.map { o ->
            val key = o.getString("secret").trim()
            sealed(SecretPurpose.API_KEYS, "api_keys", key).apply {
                put("provider", o.getString("provider"))
                put("nickname", TextSafety.clean(o.getString("nickname"), 100))
                put("last4", key.takeLast(4))
                put("enabled", if (o.getInt("enabled") != 0) 1 else 0)
                put("sort_order", o.getLong("sort_order"))
                put("state", if (o.getString("state") == "NOT_WORKING") "NOT_WORKING" else "OK")
                put("created_at", o.getLong("created_at"))
            }
        }
        return Secrets(details, added)
    }

    /** One restore, inside its transaction. */
    private inner class Restore(private val mode: Mode, private val context: CoroutineContext) {
        val goneKeys = HashSet<String>()
        val oldPhotos = HashSet<String>()
        val oldFiles = HashSet<String>()
        val newPhotos = ArrayList<File>()

        /** Canonical key to this phone's own address of a kept file. An address from the backup is never used. */
        private val keptHere = HashMap<String, String>()
        private val linkIds = HashMap<Long, Long>() // id in the backup to id here
        private val profileIds = HashMap<Long, Long>()
        private val overflowIds = HashMap<Long, Long>() // a profile over the limit of 3, now a saved profile
        private val savedIds = HashMap<Long, Long>()
        private val persons = HashMap<Long, Long>()
        private val folderPaths = HashMap<String, String>()

        private var links = 0
        private var profiles = 0
        private var savedProfiles = 0
        private var history = 0
        private var waiting = 0

        fun run(d: SQLiteDatabase, reader: BackupFormat.Reader, first: Record?, sealed: Secrets): DataCounts {
            d.rawQuery("SELECT canonical_key, url FROM links WHERE url LIKE '$KEPT%'", null).use { c ->
                while (c.moveToNext()) keptHere[c.getString(0)] = c.getString(1)
            }
            RemovedSql.query(d, "canonical_key LIKE '$KEPT%'").forEach { keptHere.putIfAbsent(it.link.canonicalKey, it.link.url) }
            if (mode == Mode.REPLACE) clear(d)
            val foldersBefore = count(d, "folders")

            sealed.personal.forEach { d.insertOrThrow("personal_details", null, it) }
            sealed.keys.forEach { d.insertOrThrow("api_keys", null, it) }

            var record = first
            while (record != null) {
                context.ensureActive()
                apply(d, record.type, record.o)
                record = reader.next()
            }

            if (history > 0) d.execSQL("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY visited_at DESC, id DESC LIMIT 1000)")
            if (mode == Mode.REPLACE) {
                FolderSql.seedDefaults(d, now())
                forgetStillUsed(d)
            }
            return DataCounts(links, count(d, "folders") - foldersBefore, profiles, savedProfiles, sealed.personal.size, sealed.keys.size, history, waiting)
        }

        private fun clear(d: SQLiteDatabase) {
            d.rawQuery("SELECT canonical_key FROM links", null).use { c -> while (c.moveToNext()) goneKeys += c.getString(0) }
            oldFiles += keptHere.values
            d.rawQuery(
                "SELECT photo_file FROM my_profiles UNION SELECT photo_file FROM saved_profiles " +
                    "UNION SELECT value FROM settings WHERE name = '$PHOTO_SETTING'",
                null,
            ).use { c -> while (c.moveToNext()) if (!c.isNull(0)) oldPhotos += c.getString(0) }
            CLEARED.forEach { d.delete(it, null, null) }
            SqliteSettingsRepository.IN_BACKUP.forEach { d.delete("settings", "name = ?", arrayOf(it)) }
        }

        private fun forgetStillUsed(d: SQLiteDatabase) {
            d.rawQuery("SELECT canonical_key FROM links", null).use { c -> while (c.moveToNext()) goneKeys -= c.getString(0) }
            d.rawQuery("SELECT url FROM links WHERE url LIKE '$KEPT%'", null).use { c -> while (c.moveToNext()) oldFiles -= c.getString(0) }
            RemovedSql.query(d, "canonical_key LIKE '$KEPT%'").forEach { oldFiles -= it.link.url }
        }

        private fun apply(d: SQLiteDatabase, type: String, o: JSONObject) {
            when (type) {
                BackupFormat.LINK -> link(d, o)
                "settings" -> setting(d, o)
                "folders" -> folder(d, o)
                "creators" -> creator(d, o)
                "creator_matches" -> match(d, o)
                "creator_sites" -> site(d, o)
                "site_prices" -> price(d, o)
                "my_profiles" -> profile(d, o)
                "my_profile_links" -> profileLink(d, o)
                "removed_links" -> removed(d, o)
                "saved_profiles" -> savedProfile(d, o)
                "saved_folders" -> savedIds[o.getLong("profile_id")]?.let { id ->
                    val path = FolderNormalizer.stripHidden(TextSafety.clean(o.getString("path"), MAX_PATH))
                    if (path.isNotEmpty()) insert(d, "saved_folders", values("profile_id" to id, "path" to path))
                }
                "saved_links" -> savedLink(d, o)
                "history" -> visit(d, o)
                "pending" -> pending(d, o)
                // Secrets after the other records cannot be sealed inside the transaction: not a file this app wrote.
                else -> fail(BackupError.DAMAGED)
            }
        }

        // ---- links ----

        /** A link from the backup after the same address check as saving. Null = not usable, it is left out. */
        private fun checked(o: JSONObject): LinkItem? {
            val link = RemovedSql.decode(o.toString())
            val web = link.kind == LinkKind.LINK || link.kind == LinkKind.MAP && !link.url.startsWith("geo:")
            val address: Pair<String, String> = when {
                link.kind == LinkKind.FILE -> {
                    if (!KEPT_KEY.matches(link.canonicalKey)) return null
                    val url = keptHere.getOrPut(link.canonicalKey) { KEPT + UUID.randomUUID().toString().replace("-", "") }
                    url to link.canonicalKey
                }
                web -> {
                    if (UrlSafety.parse(link.url) == null) return null
                    link.url to CanonicalKeys.keyOf(link.url).ifEmpty { return null }
                }
                else -> ItemAddress.of(link.kind, link.detail)?.let { it.url to it.key } ?: return null
            }
            return link.copy(
                url = address.first,
                canonicalKey = address.second,
                domain = if (web) UrlUtils.domainOf(address.first) else TextSafety.clean(link.domain, 300),
                title = TextSafety.clean(link.title, MAX_TITLE),
                description = TextSafety.clean(link.description, MAX_TEXT),
                detail = TextSafety.clean(link.detail, MAX_TEXT),
                imageUrl = safe(link.imageUrl),
                faviconUrl = safe(link.faviconUrl),
                socialApp = link.socialApp?.let { TextSafety.clean(it, 60) },
                creatorId = link.creatorId?.let { TextSafety.clean(it, 200) },
                creatorName = link.creatorName?.let { TextSafety.clean(it, 200) },
                brand = link.brand?.let { TextSafety.clean(it, 200) },
                price = link.price?.let { TextSafety.clean(it, 60) },
                originalPrice = link.originalPrice?.let { TextSafety.clean(it, 60) },
                tags = link.tags.mapNotNull { tag ->
                    FolderNormalizer.normalizePath(tag.folderPath).takeIf { it.isNotEmpty() }?.let { LinkTag(it, tag.source, tag.createdAt) }
                },
            )
        }

        private fun link(d: SQLiteDatabase, o: JSONObject) {
            val incoming = checked(o) ?: return
            val here = LinkSql.one(d, "l.canonical_key = ?", incoming.canonicalKey) ?: LinkSql.one(d, "l.url = ?", incoming.url)
            val id: Long
            if (here == null) {
                id = d.insertOrThrow("links", null, LinkSql.values(incoming, folderFor(d, incoming)))
                tags(d, id, incoming.tags)
                links++
            } else {
                id = here.id
                // The newer row wins (PARITY L09, E11); LinkMerge keeps cart, order, tags and locks of the other one.
                val (keep, other) = if (incoming.updatedAt > here.updatedAt) incoming to here else here to incoming
                // The same row twice (a second restore) is not run through the rules: they would tidy it and count it as news.
                var merged = if (incoming.copy(id = id, tags = here.tags) == here) {
                    here.copy(tags = (here.tags + incoming.tags).distinctBy { it.folderPath.lowercase() })
                } else {
                    LinkMerge.mergeDuplicates(keep, listOf(other)).copy(id = id, createdAt = minOf(here.createdAt, incoming.createdAt))
                }
                if (LinkSql.taken(d, "url", merged.url, id)) merged = merged.copy(url = here.url)
                if (LinkSql.taken(d, "canonical_key", merged.canonicalKey, id)) merged = merged.copy(canonicalKey = here.canonicalKey)
                val known = here.tags.mapTo(HashSet()) { it.folderPath.lowercase() }
                val added = merged.tags.filter { it.folderPath.lowercase() !in known }
                if (merged.copy(tags = here.tags) != here || added.isNotEmpty()) {
                    d.update("links", LinkSql.values(merged, folderFor(d, merged)), "id = ?", arrayOf(id.toString()))
                    tags(d, id, added)
                    FolderSql.removeTagsEqualToMain(d, id)
                    links++
                }
            }
            linkIds[o.getLong("id")] = id
        }

        // Thousands of links share a few folders.
        private fun folderFor(d: SQLiteDatabase, link: LinkItem): String = folderPaths.getOrPut("${link.category}/${link.folderPath}") {
            FolderSql.resolve(d, link.category, link.socialApp, link.folderPath, now())
        }

        private fun tags(d: SQLiteDatabase, id: Long, tags: List<LinkTag>) {
            // Not FolderSql.addTag: it would make a tag's automatic folder a user one, and origins come from the backup.
            tags.forEach { FolderSql.insertTag(d, id, FolderSql.ensureTree(d, it.folderPath, now(), upgradeExisting = false), it.source, it.createdAt) }
        }

        private fun removed(d: SQLiteDatabase, o: JSONObject) {
            val link = checked(o.getJSONObject("link")) ?: return
            val at = o.getLong("removed_at")
            // Saved now, or removed here already: nothing to add.
            if (LinkSql.one(d, "l.canonical_key = ?", link.canonicalKey) != null) return
            if (exists(d, "removed_links", "canonical_key = ? AND removed_at = ?", link.canonicalKey, at.toString())) return
            val wanted = o.getJSONArray("profiles")
            val kept = JSONArray()
            for (i in 0 until wanted.length()) {
                val pair = wanted.getJSONArray(i)
                profileIds[pair.getLong(0)]?.let { kept.put(JSONArray().put(it).put(pair.getLong(1))) }
            }
            val id = newLinkId(d)
            val stored = link.copy(id = id)
            d.insertOrThrow(
                "removed_links", null,
                values("id" to id, "canonical_key" to stored.canonicalKey, "link" to RemovedSql.encode(stored), "profiles" to kept.toString(), "removed_at" to at),
            )
        }

        /** Takes the next link ID, so no later link gets the one a removed link waits under. */
        private fun newLinkId(d: SQLiteDatabase): Long {
            d.execSQL("INSERT INTO sqlite_sequence(name, seq) SELECT 'links', 0 WHERE NOT EXISTS (SELECT 1 FROM sqlite_sequence WHERE name = 'links')")
            d.execSQL("UPDATE sqlite_sequence SET seq = seq + 1 WHERE name = 'links'")
            return d.rawQuery("SELECT seq FROM sqlite_sequence WHERE name = 'links'", null).use { it.moveToFirst(); it.getLong(0) }
        }

        // ---- settings, folders, creators, shops ----

        /** A merge only fills in what is not set here; a replace starts from an empty table. */
        private fun setting(d: SQLiteDatabase, o: JSONObject) {
            val name = o.getString("name")
            if (name !in SqliteSettingsRepository.IN_BACKUP || exists(d, "settings", "name = ?", name)) return
            val value = if (name == PHOTO_SETTING) newPhoto(o) ?: return else cleanLines(o.getString("value"))
            insert(d, "settings", values("name" to name, "value" to value))
        }

        private fun folder(d: SQLiteDatabase, o: JSONObject) {
            val path = FolderNormalizer.normalizePath(o.getString("path"))
            if (path.isEmpty()) return
            val new = FolderSql.find(d, path) == null
            val stored = FolderSql.ensureTree(d, path, now(), FolderOrigin.fromName(o.getString("origin")))
            if (new) d.execSQL("UPDATE folders SET created_at = ? WHERE path = ?", arrayOf<Any>(o.getLong("created_at"), stored))
        }

        /** What is known here stays; the backup fills the gaps (PARITY I05). People get numbers of this phone. */
        private fun creator(d: SQLiteDatabase, o: JSONObject) {
            val id = o.getString("id").trim().lowercase()
            if (id.isEmpty() || id.length > 200) return
            val bio = JSONArray(o.getString("bio_links")).let { a -> (0 until a.length()).mapNotNull { safe(a.getString(it)) } }
            val row = values(
                "id" to id,
                "platform" to TextSafety.clean(o.getString("platform"), 60),
                "handle" to TextSafety.clean(o.getString("handle"), 200),
                "display_name" to o.text("display_name")?.let { TextSafety.clean(it, 200) },
                "profile_url" to safe(o.getString("profile_url")).orEmpty(),
                "avatar_url" to safe(o.text("avatar_url")),
                "followers" to o.number("followers"),
                "bio_links" to JSONArray(bio).toString(),
                "updated_at" to o.getLong("updated_at"),
            )
            val here = exists(d, "creators", "id = ?", id)
            if (here) {
                for (column in listOf("display_name", "avatar_url", "followers")) {
                    val value = row.get(column) ?: continue
                    d.execSQL("UPDATE creators SET $column = ? WHERE id = ? AND $column IS NULL", arrayOf(value, id))
                }
            } else {
                d.insertOrThrow("creators", null, row)
            }
            val theirs = o.number("person_id") ?: return
            val mine = d.rawQuery("SELECT person_id FROM creators WHERE id = ?", arrayOf(id)).use {
                if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
            }
            val target = persons[theirs]
            when {
                mine == null -> {
                    val person = target ?: d.rawQuery("SELECT COALESCE(MAX(person_id), 0) + 1 FROM creators", null).use { it.moveToFirst(); it.getLong(0) }
                    persons[theirs] = person
                    // Separated on this phone stays separated.
                    val separated = here && exists(d, "creator_matches", "answer = 'NO' AND (a_id = ? OR b_id = ?)", id, id)
                    if (!separated) d.execSQL("UPDATE creators SET person_id = ? WHERE id = ?", arrayOf<Any>(person, id))
                }
                target != null && target != mine -> {
                    d.execSQL("UPDATE creators SET person_id = ? WHERE person_id = ?", arrayOf<Any>(mine, target))
                    persons[theirs] = mine
                }
                else -> persons[theirs] = mine
            }
        }

        private fun match(d: SQLiteDatabase, o: JSONObject) {
            val a = o.getString("a_id")
            val b = o.getString("b_id")
            val answer = o.text("answer")?.takeIf { it == "YES" || it == "NO" }
            val strength = if (o.getString("strength") == "STRONG") "STRONG" else "NAME"
            // The table's own order check, asked before it can stop the whole restore.
            val ordered = d.rawQuery("SELECT ? < ?", arrayOf(a, b)).use { it.moveToFirst() && it.getInt(0) == 1 }
            if (!ordered) return
            insert(d, "creator_matches", values("a_id" to a, "b_id" to b, "strength" to strength, "answer" to answer, "updated_at" to o.getLong("updated_at")))
            if (answer != null) d.execSQL("UPDATE creator_matches SET answer = ? WHERE a_id = ? AND b_id = ? AND answer IS NULL", arrayOf<Any>(answer, a, b))
        }

        private fun site(d: SQLiteDatabase, o: JSONObject) {
            val creator = o.getString("creator_id")
            val url = safe(o.getString("url")) ?: return
            if (!exists(d, "creators", "id = ?", creator)) return
            insert(
                d, "creator_sites",
                values(
                    "creator_id" to creator, "url" to url, "domain" to UrlUtils.domainOf(url).ifEmpty { return },
                    "kind" to if (o.getString("kind") == "SHOP") "SHOP" else "POPULAR",
                    "added_by_user" to o.flag("added_by_user"), "checked_at" to o.getLong("checked_at"),
                ),
            )
        }

        private fun price(d: SQLiteDatabase, o: JSONObject) {
            val domain = TextSafety.clean(o.getString("domain"), 300).lowercase()
            val min = o.getDouble("min_price")
            val max = o.getDouble("max_price")
            if (domain.isEmpty() || !min.isFinite() || !max.isFinite()) return
            val at = o.getLong("updated_at")
            if (exists(d, "site_prices", "domain = ? AND updated_at >= ?", domain, at.toString())) return
            d.insertWithOnConflict(
                "site_prices", null,
                values(
                    "domain" to domain, "min_price" to minOf(min, max), "max_price" to maxOf(min, max),
                    "currency" to o.text("currency")?.let { TextSafety.clean(it, 10) },
                    "source" to TextSafety.clean(o.getString("source"), 20),
                    "approximate" to o.flag("approximate"), "updated_at" to at,
                ),
                SQLiteDatabase.CONFLICT_REPLACE,
            )
        }

        // ---- profiles ----

        /** The same collection (by share ID) is joined. Over the limit of 3 it becomes a saved profile, so nothing is lost. */
        private fun profile(d: SQLiteDatabase, o: JSONObject) {
            val share = TextSafety.clean(o.getString("share_id"), 64).ifEmpty { return }
            val old = o.getLong("id")
            val here = d.rawQuery("SELECT id FROM my_profiles WHERE share_id = ?", arrayOf(share)).use { if (it.moveToFirst()) it.getLong(0) else null }
            if (here != null) {
                profileIds[old] = here
                return
            }
            val name = TextSafety.clean(o.getString("name"), 60)
            val about = TextSafety.clean(o.getString("about"), 300)
            if (count(d, "my_profiles") < MAX_PROFILES) {
                profileIds[old] = d.insertOrThrow(
                    "my_profiles", null,
                    values("share_id" to share, "name" to name, "about" to about, "photo_file" to newPhoto(o), "created_at" to o.getLong("created_at")),
                )
                profiles++
            } else if (!exists(d, "saved_profiles", "share_id = ?", share)) {
                val owner = d.rawQuery("SELECT value FROM settings WHERE name = 'username'", null).use { if (it.moveToFirst()) it.getString(0) else name }
                overflowIds[old] = d.insertOrThrow(
                    "saved_profiles", null,
                    values(
                        "kind" to "profile", "share_id" to share, "owner_name" to owner, "name" to name, "about" to about,
                        "title" to freeTitle(d, "$owner $name".trim()), "shared_on" to "", "received_at" to now(), "photo_file" to newPhoto(o),
                    ),
                )
                savedProfiles++
            }
        }

        private fun profileLink(d: SQLiteDatabase, o: JSONObject) {
            val link = linkIds[o.getLong("link_id")] ?: return
            val profile = o.getLong("profile_id")
            val overflow = overflowIds[profile]
            if (overflow != null) {
                val item = LinkSql.one(d, "l.id = ?", link.toString()) ?: return
                if (UrlSafety.parse(item.url) == null) return // a phone number or a file is not part of a saved profile
                insert(
                    d, "saved_links",
                    values(
                        "profile_id" to overflow, "url" to item.url, "title" to item.title, "description" to item.description,
                        "category" to item.category.name, "folders" to JSONArray().put(item.folderPath).toString(),
                        "price_now" to item.price, "price_was" to item.originalPrice, "sold_out" to if (item.soldOut) 1 else 0,
                        "price_approx" to if (item.priceApprox) 1 else 0, "image_url" to item.imageUrl,
                    ),
                )
                insert(d, "saved_folders", values("profile_id" to overflow, "path" to item.folderPath))
            } else {
                val id = profileIds[profile] ?: return
                insert(d, "my_profile_links", values("profile_id" to id, "link_id" to link, "added_at" to o.getLong("added_at")))
            }
        }

        private fun savedProfile(d: SQLiteDatabase, o: JSONObject) {
            val share = TextSafety.clean(o.getString("share_id"), 64)
            val at = o.getLong("received_at")
            if (exists(d, "saved_profiles", "share_id = ? AND received_at = ?", share, at.toString())) return // already here
            savedIds[o.getLong("id")] = d.insertOrThrow(
                "saved_profiles", null,
                values(
                    "kind" to if (o.getString("kind") == "library") "library" else "profile",
                    "share_id" to share,
                    "owner_name" to TextSafety.clean(o.getString("owner_name"), 60),
                    "name" to o.text("name")?.let { TextSafety.clean(it, 60) },
                    "about" to o.text("about")?.let { TextSafety.clean(it, 300) },
                    "title" to freeTitle(d, TextSafety.clean(o.getString("title"), 200)),
                    "shared_on" to TextSafety.clean(o.getString("shared_on"), 40),
                    "received_at" to at,
                    "photo_file" to newPhoto(o),
                ),
            )
            savedProfiles++
        }

        private fun savedLink(d: SQLiteDatabase, o: JSONObject) {
            val profile = savedIds[o.getLong("profile_id")] ?: return
            val url = o.getString("url")
            if (UrlSafety.parse(url) == null) return
            val folders = JSONArray(o.getString("folders"))
            val names = (0 until folders.length()).map { FolderNormalizer.stripHidden(TextSafety.clean(folders.getString(it), MAX_PATH)) }
            fun optional(name: String, max: Int) = o.text(name)?.let { TextSafety.clean(it, max) }
            insert(
                d, "saved_links",
                values(
                    "profile_id" to profile, "url" to url,
                    "title" to TextSafety.clean(o.getString("title"), MAX_TITLE),
                    "description" to TextSafety.clean(o.getString("description"), MAX_TEXT),
                    "category" to TextSafety.clean(o.getString("category"), 20),
                    "folders" to JSONArray(names).toString(),
                    "site_name" to optional("site_name", 100), "price_now" to optional("price_now", 60),
                    "price_was" to optional("price_was", 60), "price_currency" to optional("price_currency", 10),
                    "sold_out" to o.flag("sold_out"), "price_approx" to o.flag("price_approx"),
                    "creator_site" to optional("creator_site", 100), "creator_handle" to optional("creator_handle", 200),
                    "image_url" to safe(o.text("image_url")),
                ),
            )
        }

        private fun freeTitle(d: SQLiteDatabase, base: String): String {
            var title = base
            var n = 2
            while (exists(d, "saved_profiles", "title = ?", title)) title = "$base (${n++})"
            return title
        }

        // ---- history, waiting links ----

        private fun visit(d: SQLiteDatabase, o: JSONObject) {
            val url = o.getString("url")
            val at = o.getLong("visited_at")
            if (UrlSafety.parse(url) == null || exists(d, "history", "url = ? AND visited_at = ?", url, at.toString())) return
            d.insertOrThrow("history", null, values("url" to url, "title" to TextSafety.clean(o.getString("title"), MAX_TITLE), "visited_at" to at))
            history++
        }

        private fun pending(d: SQLiteDatabase, o: JSONObject) {
            val url = o.getString("url")
            if (UrlSafety.parse(url) == null || exists(d, "links", "canonical_key = ? OR url = ?", CanonicalKeys.keyOf(url), url)) return
            val added = insert(
                d, "pending",
                values(
                    "url" to url, "title" to o.text("title")?.let { TextSafety.clean(it, MAX_TITLE) },
                    "folder_path" to o.text("folder_path")?.let { FolderNormalizer.normalizePath(it).ifEmpty { null } },
                    "added_at" to o.getLong("added_at"), "attempts" to o.getInt("attempts").coerceIn(0, 1_000),
                    "last_error" to o.text("last_error")?.let { TextSafety.clean(it, 40) },
                    "extras" to o.text("extras")?.let { PendingSql.encode(PendingSql.decode(it.take(MAX_TEXT))) },
                ),
            )
            if (added) waiting++
        }

        /** A new file from the record's picture, under a name of our own. Null = no usable picture. */
        private fun newPhoto(o: JSONObject): String? {
            val bytes = try {
                Base64.decode(o.text("photo") ?: return null, Base64.DEFAULT)
            } catch (e: IllegalArgumentException) {
                return null
            }
            if (bytes.size !in 3..MAX_PHOTO.toInt() || bytes[0] != 0xFF.toByte() || bytes[1] != 0xD8.toByte()) return null // JPEG only
            val name = UUID.randomUUID().toString() + ".jpg"
            if (mode == Mode.COUNT) return name
            val dir = photosDir().apply { mkdirs() }
            File(dir, name).also { newPhotos += it }.writeBytes(bytes)
            return name
        }
    }

    // ---- small helpers ----

    private fun safe(url: String?): String? = url?.takeIf { UrlSafety.parse(it) != null }

    private fun JSONObject.text(name: String): String? = if (has(name)) getString(name) else null
    private fun JSONObject.number(name: String): Long? = if (has(name)) getLong(name) else null
    private fun JSONObject.flag(name: String): Int = if (getLong(name) != 0L) 1 else 0

    /** Settings that hold lists keep their line breaks; hidden characters go from every line. */
    private fun cleanLines(text: String): String = text.take(MAX_TEXT).split('\n').joinToString("\n") { TextSafety.clean(it, MAX_TEXT) }

    private fun values(vararg pairs: Pair<String, Any?>) = ContentValues().apply {
        for ((name, value) in pairs) {
            when (value) {
                null -> putNull(name)
                is String -> put(name, value)
                is Long -> put(name, value)
                is Int -> put(name, value)
                is Double -> put(name, value)
                else -> error("unsupported value")
            }
        }
    }

    /** False = a row with the same unique values is there already. */
    private fun insert(d: SQLiteDatabase, table: String, row: ContentValues): Boolean =
        d.insertWithOnConflict(table, null, row, SQLiteDatabase.CONFLICT_IGNORE) != -1L

    private fun exists(d: SQLiteDatabase, table: String, where: String, vararg args: String): Boolean =
        d.rawQuery("SELECT 1 FROM $table WHERE $where LIMIT 1", arrayOf(*args)).use { it.moveToFirst() }

    private fun count(d: SQLiteDatabase, table: String): Int =
        d.rawQuery("SELECT COUNT(*) FROM $table", null).use { it.moveToFirst(); it.getInt(0) }

    internal companion object {
        private const val KEPT = "kept:"
        private const val PHOTO_SETTING = "photo_file"
        private const val MAX_PROFILES = 3
        private const val MAX_PHOTO = 1L shl 20
        private const val MAX_TITLE = 1_000
        private const val MAX_TEXT = 10_000
        private const val MAX_PATH = 400
        private val KEPT_KEY = Regex("kept:[0-9a-f]{64}")

        /** What a replace empties; other rows go with these by cascade. */
        private val CLEARED = listOf(
            "links", "removed_links", "folders", "pending", "creators", "creator_matches", "site_prices", "my_profiles",
            "saved_profiles", "api_keys", "personal_details", "history",
        )

        /** Every column a backup covers, by table (IDs, secrets and derived columns are made again on restore). */
        val COVERED: Map<String, Set<String>> = buildMap {
            fun table(name: String, columns: String) = put(name, columns.split(' ').toSet())
            table(
                "links",
                "id url canonical_key title description image_url favicon_url domain category folder_path social_app creator_id " +
                    "is_image price original_price price_approx sold_out in_cart is_order ordered_at category_locked title_locked " +
                    "user_sorted ai_sorted_at created_at updated_at kind detail favourite seen_at duration_s brand creator_name",
            )
            table("link_tags", "link_id folder_path source created_at")
            table("folders", "id path parent_path origin created_at")
            table("pending", "id url title folder_path added_at attempts last_error extras")
            table("creators", "id platform handle display_name profile_url avatar_url followers bio_links person_id updated_at")
            table("creator_matches", "a_id b_id strength answer updated_at")
            table("creator_sites", "id creator_id url domain kind added_by_user checked_at")
            table("site_prices", "domain min_price max_price currency source approximate updated_at")
            table("my_profiles", "id share_id name about photo_file created_at")
            table("my_profile_links", "profile_id link_id added_at")
            table("saved_profiles", "id kind share_id owner_name name about title shared_on received_at photo_file")
            table("saved_folders", "profile_id path")
            table(
                "saved_links",
                "id profile_id url title description category folders site_name price_now price_was price_currency sold_out " +
                    "price_approx creator_site creator_handle image_url",
            )
            table("api_keys", "id provider nickname last4 secret_id secret enabled sort_order state created_at")
            table("personal_details", "id secret_id secret sort_order")
            table("history", "id url title visited_at")
            table("settings", "name value")
            table("removed_links", "id canonical_key link profiles removed_at")
        }

        /**
         * Caches, counters and waiting times that the app builds again: AI answers and model lists, today's AI use, resting
         * keys, links waiting for AI, shop check times, and the unused import journal.
         */
        val LEFT_OUT: Set<String> = setOf("ai_cache", "ai_models", "ai_usage", "ai_queue", "api_key_rests", "site_checks", "import_journal")

        val TABLES: Array<String> = (COVERED.keys + LEFT_OUT).toTypedArray()
    }
}
