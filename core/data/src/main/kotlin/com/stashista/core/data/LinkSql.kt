package com.stashista.core.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.LinkTag
import com.stashista.core.model.TagSource

/** Reading and writing link rows. Tags come with the row in one statement, so a list is always consistent. */
internal object LinkSql {
    /** SQLite allows 999 bound values in version 3.18 (Android 8). */
    const val MAX_ARGS = 900

    private const val SELECT =
        "SELECT l.id, l.url, l.canonical_key, l.title, l.description, l.image_url, l.favicon_url, l.domain, l.category, " +
            "l.folder_path, l.social_app, l.creator_id, l.is_image, l.price, l.original_price, l.price_approx, l.sold_out, " +
            "l.in_cart, l.is_order, l.ordered_at, l.category_locked, l.title_locked, l.user_sorted, l.ai_sorted_at, " +
            "l.created_at, l.updated_at, l.kind, l.detail, l.favourite, l.seen_at, l.duration_s, l.brand, l.creator_name, " +
            "t.folder_path, t.source, t.created_at " +
            "FROM links l LEFT JOIN link_tags t ON t.link_id = l.id"

    const val NEWEST_FIRST = "l.created_at DESC, l.id DESC"

    /** Links matching [where] (null = all), with their tags. [order] must put each link's rows next to each other. */
    fun query(db: SQLiteDatabase, where: String? = null, args: Array<String> = emptyArray(), order: String = NEWEST_FIRST): List<LinkItem> {
        val sql = buildString {
            append(SELECT)
            if (where != null) append(" WHERE ").append(where)
            append(" ORDER BY ").append(order).append(", t.created_at ASC, t.folder_path ASC")
        }
        return db.rawQuery(sql, args).use(::read)
    }

    fun one(db: SQLiteDatabase, where: String, vararg args: String): LinkItem? = query(db, where, arrayOf(*args)).firstOrNull()

    fun byIds(db: SQLiteDatabase, ids: Collection<Long>): List<LinkItem> {
        val rows = ArrayList<LinkItem>()
        ids.inChunks { marks, args -> rows += query(db, "l.id IN ($marks)", args) }
        return rows
    }

    private fun read(c: Cursor): List<LinkItem> {
        val out = ArrayList<LinkItem>(c.count.coerceAtLeast(0))
        var tags = ArrayList<LinkTag>()
        var current: LinkItem? = null
        fun flush() {
            current?.let { out += if (tags.isEmpty()) it else it.copy(tags = tags) }
            tags = ArrayList()
        }
        while (c.moveToNext()) {
            val id = c.getLong(0)
            if (current?.id != id) {
                flush()
                current = LinkItem(
                    id = id,
                    url = c.getString(1),
                    canonicalKey = c.getString(2),
                    title = c.getString(3),
                    description = c.getString(4),
                    imageUrl = c.str(5),
                    faviconUrl = c.str(6),
                    domain = c.getString(7),
                    category = LinkCategory.fromName(c.getString(8)),
                    folderPath = c.getString(9),
                    socialApp = c.str(10),
                    creatorId = c.str(11),
                    isImage = c.getInt(12) != 0,
                    price = c.str(13),
                    originalPrice = c.str(14),
                    priceApprox = c.getInt(15) != 0,
                    soldOut = c.getInt(16) != 0,
                    inCart = c.getInt(17) != 0,
                    isOrder = c.getInt(18) != 0,
                    orderedAt = if (c.isNull(19)) null else c.getLong(19),
                    categoryLocked = c.getInt(20) != 0,
                    titleLocked = c.getInt(21) != 0,
                    userSorted = c.getInt(22) != 0,
                    aiSortedAt = if (c.isNull(23)) null else c.getLong(23),
                    createdAt = c.getLong(24),
                    updatedAt = c.getLong(25),
                    kind = LinkKind.fromName(c.getString(26)),
                    detail = c.getString(27),
                    favourite = c.getInt(28) != 0,
                    seenAt = if (c.isNull(29)) null else c.getLong(29),
                    durationSec = if (c.isNull(30)) null else c.getInt(30),
                    brand = c.str(31),
                    creatorName = c.str(32),
                )
            }
            if (!c.isNull(33)) tags += LinkTag(c.getString(33), TagSource.fromName(c.getString(34)), c.getLong(35))
        }
        flush()
        return out
    }

    /** Every column except the id. */
    fun values(link: LinkItem, folderPath: String): ContentValues = ContentValues().apply {
        put("url", link.url)
        put("canonical_key", link.canonicalKey)
        put("title", link.title)
        put("description", link.description)
        put("image_url", link.imageUrl)
        put("favicon_url", link.faviconUrl)
        put("domain", link.domain)
        put("category", link.category.name)
        put("folder_path", folderPath)
        put("social_app", link.socialApp)
        put("creator_id", link.creatorId)
        put("is_image", link.isImage.toInt())
        put("price", link.price)
        put("original_price", link.originalPrice)
        put("price_approx", link.priceApprox.toInt())
        put("sold_out", link.soldOut.toInt())
        put("in_cart", link.inCart.toInt())
        put("is_order", link.isOrder.toInt())
        put("ordered_at", link.orderedAt)
        put("category_locked", link.categoryLocked.toInt())
        put("title_locked", link.titleLocked.toInt())
        put("user_sorted", link.userSorted.toInt())
        put("ai_sorted_at", link.aiSortedAt)
        put("created_at", link.createdAt)
        put("updated_at", link.updatedAt)
        put("kind", link.kind.name)
        put("detail", link.detail)
        put("favourite", link.favourite.toInt())
        put("seen_at", link.seenAt)
        put("duration_s", link.durationSec)
        put("brand", link.brand)
        put("creator_name", link.creatorName)
    }

    /** True when another row than [exceptId] already has [value] in the unique column [column]. */
    fun taken(db: SQLiteDatabase, column: String, value: String, exceptId: Long): Boolean =
        db.rawQuery("SELECT 1 FROM links WHERE $column = ? AND id <> ? LIMIT 1", arrayOf(value, exceptId.toString())).use { it.moveToFirst() }

    private fun Cursor.str(i: Int): String? = if (isNull(i)) null else getString(i)
    private fun Boolean.toInt() = if (this) 1 else 0
}

/** Runs [block] with the IDs in groups small enough for SQLite: the `?,?,?` text and its arguments. */
internal inline fun Collection<Long>.inChunks(block: (marks: String, args: Array<String>) -> Unit) {
    distinct().chunked(LinkSql.MAX_ARGS).forEach { chunk ->
        block(chunk.joinToString(",") { "?" }, Array(chunk.size) { chunk[it].toString() })
    }
}
