package com.stashista.core.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.LinkTag
import com.stashista.core.model.TagSource
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * "Recently removed" (REDESIGN 5.1): the whole link as JSON plus its collections, in a table of its own, so no list, count or
 * duplicate check can show a removed link. Every function runs inside the caller's transaction.
 */
internal object RemovedSql {
    /** [profiles]: collection ID to the time the link was added to it. */
    class Row(val link: LinkItem, val removedAt: Long, val profiles: List<Pair<Long, Long>>)

    /** Moves the links to `removed_links`; tag, collection and AI queue rows cascade. Returns their keys. */
    fun moveAway(db: SQLiteDatabase, ids: Collection<Long>, now: Long): Set<String> {
        val keys = HashSet<String>()
        ids.inChunks { marks, args ->
            val profiles = HashMap<Long, JSONArray>()
            db.rawQuery("SELECT link_id, profile_id, added_at FROM my_profile_links WHERE link_id IN ($marks)", args).use { c ->
                while (c.moveToNext()) profiles.getOrPut(c.getLong(0)) { JSONArray() }.put(JSONArray().put(c.getLong(1)).put(c.getLong(2)))
            }
            for (link in LinkSql.query(db, "l.id IN ($marks)", args)) {
                val values = ContentValues().apply {
                    put("id", link.id)
                    put("canonical_key", link.canonicalKey)
                    put("link", encode(link))
                    put("profiles", (profiles[link.id] ?: JSONArray()).toString())
                    put("removed_at", now)
                }
                db.insertOrThrow("removed_links", null, values)
                keys += link.canonicalKey
            }
            db.delete("links", "id IN ($marks)", args)
        }
        return keys
    }

    /** Newest first. A row that cannot be read is left out here but stays in the table. */
    fun query(db: SQLiteDatabase, where: String = "1", args: Array<String> = emptyArray()): List<Row> =
        db.rawQuery("SELECT link, removed_at, profiles FROM removed_links WHERE $where ORDER BY removed_at DESC, id DESC", args).use { c ->
            buildList { while (c.moveToNext()) row(c)?.let(::add) }
        }

    private fun row(c: Cursor): Row? = try {
        val profiles = JSONArray(c.getString(2))
        Row(decode(c.getString(0)), c.getLong(1), List(profiles.length()) { i -> profiles.getJSONArray(i).let { it.getLong(0) to it.getLong(1) } })
    } catch (e: JSONException) {
        null
    }

    /** Every field of [LinkItem]; RemovedLinksTest fails when a new one is forgotten. A null value is left out. */
    internal fun encode(l: LinkItem): String = JSONObject()
        .put("id", l.id).put("url", l.url).put("canonicalKey", l.canonicalKey).put("title", l.title).put("description", l.description)
        .put("imageUrl", l.imageUrl).put("faviconUrl", l.faviconUrl).put("domain", l.domain).put("category", l.category.name)
        .put("folderPath", l.folderPath).put("socialApp", l.socialApp).put("creatorId", l.creatorId).put("isImage", l.isImage)
        .put("price", l.price).put("originalPrice", l.originalPrice).put("priceApprox", l.priceApprox).put("soldOut", l.soldOut)
        .put("inCart", l.inCart).put("isOrder", l.isOrder).put("orderedAt", l.orderedAt).put("categoryLocked", l.categoryLocked)
        .put("titleLocked", l.titleLocked).put("userSorted", l.userSorted).put("aiSortedAt", l.aiSortedAt)
        .put("createdAt", l.createdAt).put("updatedAt", l.updatedAt).put("kind", l.kind.name).put("detail", l.detail)
        .put("favourite", l.favourite).put("seenAt", l.seenAt).put("durationSec", l.durationSec).put("brand", l.brand)
        .put("creatorName", l.creatorName)
        .put("tags", JSONArray().apply {
            l.tags.forEach { put(JSONObject().put("path", it.folderPath).put("source", it.source.name).put("at", it.createdAt)) }
        })
        .toString()

    internal fun decode(json: String): LinkItem {
        val o = JSONObject(json)
        fun str(name: String) = if (o.has(name)) o.getString(name) else null
        fun long(name: String) = if (o.has(name)) o.getLong(name) else null
        val tags = o.getJSONArray("tags")
        return LinkItem(
            id = o.getLong("id"),
            url = o.getString("url"),
            canonicalKey = o.getString("canonicalKey"),
            title = o.getString("title"),
            description = o.getString("description"),
            imageUrl = str("imageUrl"),
            faviconUrl = str("faviconUrl"),
            domain = o.getString("domain"),
            category = LinkCategory.fromName(o.getString("category")),
            folderPath = o.getString("folderPath"),
            tags = List(tags.length()) { i ->
                tags.getJSONObject(i).let { LinkTag(it.getString("path"), TagSource.fromName(it.getString("source")), it.getLong("at")) }
            },
            socialApp = str("socialApp"),
            creatorId = str("creatorId"),
            isImage = o.getBoolean("isImage"),
            price = str("price"),
            originalPrice = str("originalPrice"),
            priceApprox = o.getBoolean("priceApprox"),
            soldOut = o.getBoolean("soldOut"),
            inCart = o.getBoolean("inCart"),
            isOrder = o.getBoolean("isOrder"),
            orderedAt = long("orderedAt"),
            categoryLocked = o.getBoolean("categoryLocked"),
            titleLocked = o.getBoolean("titleLocked"),
            userSorted = o.getBoolean("userSorted"),
            aiSortedAt = long("aiSortedAt"),
            createdAt = o.getLong("createdAt"),
            updatedAt = o.getLong("updatedAt"),
            kind = LinkKind.fromName(o.getString("kind")),
            detail = o.getString("detail"),
            favourite = o.getBoolean("favourite"),
            seenAt = long("seenAt"),
            durationSec = long("durationSec")?.toInt(),
            brand = str("brand"),
            creatorName = str("creatorName"),
        )
    }
}
