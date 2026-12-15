package com.stashista.core.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.stashista.core.model.Creator
import com.stashista.core.model.CreatorMatch
import com.stashista.core.model.CreatorRepository
import com.stashista.core.model.CreatorSite
import com.stashista.core.model.MatchStrength
import com.stashista.core.model.SiteKind
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONException

/**
 * Creators, match questions and creator sites (PLAN 4.4). An update never replaces a known value with an unknown one (PARITY I05).
 * Rows are changed with UPDATE, never "replace", so a creator's sites are not deleted by a refresh.
 */
class SqliteCreatorRepository(
    private val db: StashistaDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) : CreatorRepository {

    override fun observeAll(): Flow<List<Creator>> = db.observe("creators") { select(it, "", emptyArray()) }

    override fun observeSavedCounts(): Flow<Map<String, Int>> = db.observe("links") { d ->
        d.rawQuery("SELECT creator_id, COUNT(*) FROM links WHERE creator_id IS NOT NULL GROUP BY creator_id", null).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) }
        }
    }

    override suspend fun get(id: String): Creator? = db.read { one(it, id.trim().lowercase()) }

    override suspend fun upsert(creator: Creator) {
        val id = creator.id.trim().lowercase()
        if (id.isEmpty()) return
        db.write("creators") { d ->
            val old = one(d, id)
            if (old == null) {
                d.insertOrThrow("creators", null, values(creator.copy(id = id)))
            } else {
                val merged = Creator(
                    id = id,
                    platform = creator.platform.ifBlank { old.platform },
                    handle = creator.handle.ifBlank { old.handle },
                    displayName = creator.displayName?.takeIf { it.isNotBlank() } ?: old.displayName,
                    profileUrl = creator.profileUrl.ifBlank { old.profileUrl },
                    avatarUrl = creator.avatarUrl?.takeIf { it.isNotBlank() } ?: old.avatarUrl,
                    followers = creator.followers ?: old.followers,
                    bioLinks = creator.bioLinks.ifEmpty { old.bioLinks },
                    personId = creator.personId ?: old.personId,
                    updatedAt = maxOf(creator.updatedAt, old.updatedAt),
                )
                if (merged != old) d.update("creators", values(merged), "id = ?", arrayOf(id))
            }
        }
    }

    /** [olderThan] is a time (milliseconds), not an age: rows last updated before it, stalest first. The service picks 7 days or 24 hours. */
    override suspend fun needingRefresh(olderThan: Long, limit: Int): List<Creator> = db.read { d ->
        select(d, "WHERE updated_at < ?", arrayOf(olderThan.toString()), "updated_at ASC, id ASC", limit.coerceAtLeast(0))
    }

    // ---- match questions ----

    override fun observeOpenMatches(): Flow<List<CreatorMatch>> = db.observe("creator_matches", "creators") { d ->
        val rows = d.rawQuery(
            "SELECT a_id, b_id, strength FROM creator_matches WHERE answer IS NULL ORDER BY strength = 'STRONG' DESC, updated_at DESC, a_id, b_id",
            null,
        ).use { c -> buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getString(1), c.getString(2))) } }
        rows.mapNotNull { (a, b, strength) ->
            val ca = one(d, a)
            val cb = one(d, b)
            if (ca == null || cb == null || (ca.personId != null && ca.personId == cb.personId)) {
                null
            } else {
                CreatorMatch(ca, cb, MatchStrength.entries.firstOrNull { it.name == strength } ?: MatchStrength.NAME)
            }
        }
    }

    override suspend fun suggestMatch(a: String, b: String, strength: MatchStrength) {
        val (x, y) = ordered(a, b) ?: return
        db.write("creator_matches") { d ->
            val answer = d.rawQuery("SELECT answer FROM creator_matches WHERE a_id = ? AND b_id = ?", arrayOf(x, y)).use {
                if (it.moveToFirst()) it.getString(0) ?: "" else null // null = no row yet, "" = open question
            }
            when {
                answer == null -> d.insertOrThrow("creator_matches", null, matchValues(x, y, strength))
                answer.isEmpty() && strength == MatchStrength.STRONG ->
                    d.execSQL("UPDATE creator_matches SET strength = 'STRONG', updated_at = ? WHERE a_id = ? AND b_id = ?", arrayOf<Any>(now(), x, y))
            }
        }
    }

    override suspend fun answerMatch(a: String, b: String, same: Boolean) {
        val (x, y) = ordered(a, b) ?: return
        db.write("creator_matches", "creators") { d ->
            setAnswer(d, x, y, if (same) "YES" else "NO")
            if (same) joinIn(d, x, y)
        }
    }

    override suspend fun join(a: String, b: String) {
        val (x, y) = ordered(a, b) ?: return
        db.write("creator_matches", "creators") { d ->
            setAnswer(d, x, y, "YES")
            joinIn(d, x, y)
        }
    }

    override suspend fun separate(id: String) {
        val me = id.trim().lowercase()
        db.write("creator_matches", "creators") { d ->
            val person = one(d, me)?.personId ?: return@write
            val others = d.rawQuery("SELECT id FROM creators WHERE person_id = ? AND id <> ?", arrayOf(person.toString(), me)).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            }
            d.execSQL("UPDATE creators SET person_id = NULL WHERE id = ?", arrayOf<Any>(me))
            if (others.size == 1) d.execSQL("UPDATE creators SET person_id = NULL WHERE id = ?", arrayOf<Any>(others.single()))
            others.forEach { other -> ordered(me, other)?.let { (x, y) -> setAnswer(d, x, y, "NO") } }
        }
    }

    // ---- sites ----

    // shortcut: reads every site and filters in memory, because an IN list is capped at 999 values; upgrade if sites pass a few thousand.
    override fun observeSites(creatorIds: Set<String>): Flow<List<CreatorSite>> = db.observe("creator_sites") { d ->
        if (creatorIds.isEmpty()) return@observe emptyList()
        d.rawQuery("SELECT id, creator_id, url, domain, kind, added_by_user FROM creator_sites ORDER BY id", null).use { c ->
            buildList {
                while (c.moveToNext()) {
                    if (c.getString(1) !in creatorIds) continue
                    add(CreatorSite(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), kindOf(c.getString(4)), c.getInt(5) != 0))
                }
            }
        }
    }

    /** Replaces the sites found by the app. Sites added by the user stay; an automatic site never replaces a user's site of the same domain. */
    override suspend fun putSites(creatorId: String, sites: List<CreatorSite>) {
        val id = creatorId.trim().lowercase()
        db.write("creator_sites") { d ->
            if (one(d, id) == null) return@write
            d.execSQL("DELETE FROM creator_sites WHERE creator_id = ? AND added_by_user = 0", arrayOf<Any>(id))
            for (site in sites) {
                val row = ContentValues().apply {
                    put("creator_id", id)
                    put("url", site.url)
                    put("domain", site.domain.trim().lowercase())
                    put("kind", site.kind.name)
                    put("added_by_user", if (site.addedByUser) 1 else 0)
                    put("checked_at", now())
                }
                val onConflict = if (site.addedByUser) SQLiteDatabase.CONFLICT_REPLACE else SQLiteDatabase.CONFLICT_IGNORE
                d.insertWithOnConflict("creator_sites", null, row, onConflict)
            }
        }
    }

    override suspend fun deleteSite(id: Long) {
        db.write("creator_sites") { it.delete("creator_sites", "id = ?", arrayOf(id.toString())) }
    }

    // ---- helpers ----

    // The table checks a_id < b_id with SQLite's byte order, which is UTF-8, not Kotlin's UTF-16 order.
    private fun ordered(a: String, b: String): Pair<String, String>? {
        val x = a.trim().lowercase()
        val y = b.trim().lowercase()
        if (x == y || x.isEmpty() || y.isEmpty()) return null
        return if (compareUtf8(x, y) < 0) x to y else y to x
    }

    private fun compareUtf8(x: String, y: String): Int {
        val p = x.encodeToByteArray()
        val q = y.encodeToByteArray()
        for (i in 0 until minOf(p.size, q.size)) {
            val c = (p[i].toInt() and 0xFF) - (q[i].toInt() and 0xFF)
            if (c != 0) return c
        }
        return p.size - q.size
    }

    private fun matchValues(a: String, b: String, strength: MatchStrength) = ContentValues().apply {
        put("a_id", a)
        put("b_id", b)
        put("strength", strength.name)
        putNull("answer")
        put("updated_at", now())
    }

    private fun setAnswer(d: SQLiteDatabase, a: String, b: String, answer: String) {
        d.insertWithOnConflict("creator_matches", null, matchValues(a, b, MatchStrength.NAME), SQLiteDatabase.CONFLICT_IGNORE)
        d.execSQL("UPDATE creator_matches SET answer = ?, updated_at = ? WHERE a_id = ? AND b_id = ?", arrayOf<Any>(answer, now(), a, b))
    }

    /** Both become one person; every creator already joined with either comes along. Unknown creators change nothing. */
    private fun joinIn(d: SQLiteDatabase, a: String, b: String) {
        val ca = one(d, a) ?: return
        val cb = one(d, b) ?: return
        if (ca.personId != null && ca.personId == cb.personId) return
        val old = listOfNotNull(ca.personId, cb.personId)
        val target = old.minOrNull()
            ?: d.rawQuery("SELECT COALESCE(MAX(person_id), 0) + 1 FROM creators", null).use { it.moveToFirst(); it.getLong(0) }
        val where = if (old.isEmpty()) "id IN (?, ?)" else "id IN (?, ?) OR person_id IN (${old.joinToString(",") { "?" }})"
        d.execSQL("UPDATE creators SET person_id = ? WHERE $where", (listOf<Any>(target, a, b) + old).toTypedArray())
    }

    private fun values(c: Creator) = ContentValues().apply {
        put("id", c.id)
        put("platform", c.platform)
        put("handle", c.handle)
        put("display_name", c.displayName)
        put("profile_url", c.profileUrl)
        put("avatar_url", c.avatarUrl)
        put("followers", c.followers)
        put("bio_links", JSONArray(c.bioLinks).toString())
        put("person_id", c.personId)
        put("updated_at", c.updatedAt)
    }

    private fun one(d: SQLiteDatabase, id: String): Creator? = select(d, "WHERE id = ?", arrayOf(id)).firstOrNull()

    private fun select(
        d: SQLiteDatabase,
        where: String,
        args: Array<String>,
        order: String = "handle COLLATE NOCASE, id",
        limit: Int? = null,
    ): List<Creator> = d.rawQuery(
        "SELECT id, platform, handle, display_name, profile_url, avatar_url, followers, bio_links, person_id, updated_at " +
            "FROM creators $where ORDER BY $order" + (limit?.let { " LIMIT $it" } ?: ""),
        args,
    ).use { c ->
        buildList {
            while (c.moveToNext()) {
                add(
                    Creator(
                        id = c.getString(0), platform = c.getString(1), handle = c.getString(2),
                        displayName = c.getString(3), profileUrl = c.getString(4), avatarUrl = c.getString(5),
                        followers = if (c.isNull(6)) null else c.getLong(6), bioLinks = bioLinks(c.getString(7)),
                        personId = if (c.isNull(8)) null else c.getLong(8), updatedAt = c.getLong(9),
                    ),
                )
            }
        }
    }

    private fun bioLinks(json: String): List<String> = try {
        JSONArray(json).let { a -> (0 until a.length()).map { a.getString(it) } }
    } catch (_: JSONException) {
        emptyList()
    }

    private fun kindOf(name: String) = SiteKind.entries.firstOrNull { it.name == name } ?: SiteKind.POPULAR
}
