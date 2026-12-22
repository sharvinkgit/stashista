// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.core.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.CopyResult
import com.stashista.core.model.Failure
import com.stashista.core.model.FileKeeper
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkEdit
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.LinkMerge
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.LinkTag
import com.stashista.core.model.Outcome
import com.stashista.core.model.RemovedLink
import com.stashista.core.model.SavedLink
import com.stashista.core.model.TagSource
import com.stashista.core.model.withEdit
import com.stashista.core.model.withExtras
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext

/**
 * Links in SQLite (PLAN 4.2, section 3). Whole rows are written only by [save], [addNew], [mutate] and [rekey]; every user
 * edit changes only its own columns. A change and its clean-up (empty AUTO folders, tags, ensured folders) are one
 * transaction, and deleted keys are announced after the commit.
 *
 * Removed links move to `removed_links` ([RemovedSql]); [files] loses a kept file only when its item is gone for ever.
 *
 * [scope] is passed in by the app container (no hidden scopes): it runs the one shared query behind every list.
 * Every user edit sets `updated_at`, except adding or removing a tag (PARITY E11).
 */
class SqliteLinkRepository(
    private val db: StashistaDatabase,
    scope: CoroutineScope,
    private val files: FileKeeper,
    private val deleted: DeletedKeys = DeletedKeys(),
    private val now: () -> Long = System::currentTimeMillis,
) : LinkRepository {

    private val all: Flow<List<LinkItem>> = db.observe("links", "link_tags") { LinkSql.query(it) }
        .shareIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000, replayExpirationMillis = 0), replay = 1)

    private fun select(filter: (List<LinkItem>) -> List<LinkItem>) = all.map(filter).distinctUntilChanged()

    override fun observeAll(): Flow<List<LinkItem>> = all
    override fun observeProducts() = select { l -> l.filter { it.category == LinkCategory.PRODUCT && !it.isOrder } }
    override fun observeNonProducts() = select { l -> l.filter { it.category != LinkCategory.PRODUCT } }
    override fun observeCart() = select { l -> l.filter { it.inCart && !it.isOrder } }
    override fun observeOrders() = select { l -> l.filter { it.isOrder }.sortedWith(compareByDescending<LinkItem> { it.orderedAt }.thenByDescending { it.id }) }
    override fun observeByCreators(creatorIds: Set<String>) = select { l -> l.filter { it.creatorId in creatorIds } }
    override fun observeByFolder(path: String, withSubfolders: Boolean): Flow<List<LinkItem>> {
        val target = path.trim().trimEnd('/')
        return select { l -> if (target.isEmpty()) emptyList() else l.filter { link -> link.isIn(target, withSubfolders) } }
    }

    override val deletedKeys: Flow<Set<String>> get() = deleted.flow

    // ---- reads ----

    override suspend fun get(id: Long): LinkItem? = db.read { LinkSql.one(it, "l.id = ?", id.toString()) }
    override suspend fun findByKey(key: String): LinkItem? = db.read { LinkSql.one(it, "l.canonical_key = ?", key) }
    override suspend fun findByUrl(url: String): LinkItem? = db.read { LinkSql.one(it, "l.url = ?", url) }

    override suspend fun keys(): Map<String, Long> = db.read { d ->
        d.rawQuery("SELECT canonical_key, id FROM links", null).use { c ->
            HashMap<String, Long>(c.count.coerceAtLeast(16)).also { while (c.moveToNext()) it[c.getString(0)] = c.getLong(1) }
        }
    }

    override suspend fun unsortedIds(folderPath: String?): List<Long> = db.read { d ->
        val base = "SELECT id FROM links WHERE ai_sorted_at IS NULL AND user_sorted = 0"
        val folder = folderPath?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
        val (sql, args) = if (folder == null) {
            "$base ORDER BY created_at DESC, id DESC" to emptyArray<String>()
        } else {
            val p = FolderSql.subtreeArgs(folder)
            "$base AND (${FolderSql.SUBTREE} OR id IN (SELECT link_id FROM link_tags WHERE ${FolderSql.SUBTREE})) " +
                "ORDER BY created_at DESC, id DESC" to arrayOf(p[0], p[1], p[0], p[1])
        }
        d.rawQuery(sql, args).use { c -> generateSequence { if (c.moveToNext()) c.getLong(0) else null }.toList() }
    }

    // ---- whole-row writes ----

    override suspend fun save(link: LinkItem, finishedPendingId: Long?, forAi: AiItem?): SavedLink {
        require(link.canonicalKey.isNotBlank()) { "canonicalKey must not be blank" }
        return tx("links", "link_tags", "folders", "pending", "ai_queue") { d, _ ->
            val t = now()
            val old = LinkSql.one(d, "l.canonical_key = ?", link.canonicalKey) ?: LinkSql.one(d, "l.url = ?", link.url)
            val row = if (old == null) {
                link.copy(updatedAt = t)
            } else {
                // A social link may leave a locked category and a user-chosen folder: social is never a product.
                val socialOverridesLock = link.category == LinkCategory.SOCIAL && old.category != LinkCategory.SOCIAL
                val keepLocked = old.categoryLocked && !socialOverridesLock
                val base = if (keepLocked) link.copy(category = old.category, folderPath = old.folderPath, categoryLocked = true) else link
                val keepFolder = old.userSorted && !socialOverridesLock
                base.copy(
                    id = old.id,
                    // The other unique column may belong to a different row: then the stored value stays.
                    url = if (link.url == old.url || !LinkSql.taken(d, "url", link.url, old.id)) link.url else old.url,
                    canonicalKey = if (link.canonicalKey == old.canonicalKey || !LinkSql.taken(d, "canonical_key", link.canonicalKey, old.id)) {
                        link.canonicalKey
                    } else {
                        old.canonicalKey
                    },
                    createdAt = old.createdAt,
                    inCart = old.inCart,
                    isOrder = old.isOrder,
                    orderedAt = old.orderedAt,
                    updatedAt = t,
                    title = if (old.titleLocked) old.title else base.title,
                    titleLocked = old.titleLocked || base.titleLocked,
                    folderPath = if (keepFolder) old.folderPath else base.folderPath,
                    userSorted = old.userSorted || base.userSorted,
                    creatorId = base.creatorId ?: old.creatorId,
                    aiSortedAt = base.aiSortedAt ?: old.aiSortedAt,
                    kind = if (base.kind == LinkKind.LINK) old.kind else base.kind,
                    // The user may have typed the stored value, so a page read does not replace it.
                    detail = old.detail.ifBlank { base.detail },
                    brand = old.brand ?: base.brand,
                    creatorName = old.creatorName ?: base.creatorName,
                    durationSec = base.durationSec ?: old.durationSec,
                    favourite = old.favourite || base.favourite,
                    seenAt = listOfNotNull(old.seenAt, base.seenAt).maxOrNull(),
                )
            }
            // Read here, just before the queue row goes, so a tag tapped while the page was read is not lost.
            val extras = finishedPendingId?.let { PendingSql.extras(d, "id = ?", it.toString()) }
            val chosen = if (extras == null) row else row.withExtras(extras, FolderSql.allPaths(d), t)
            val values = LinkSql.values(chosen, FolderSql.resolve(d, chosen.category, chosen.socialApp, chosen.folderPath, t))
            val saved = if (old == null) {
                SavedLink(d.insertOrThrow("links", null, values), isNew = true)
            } else {
                d.update("links", values, "id = ?", arrayOf(old.id.toString()))
                SavedLink(old.id, isNew = false)
            }
            link.tags.forEach { FolderSql.addTag(d, saved.id, it.folderPath, it.source, it.createdAt, t) }
            // A tag name makes an automatic folder: it goes when empty (REDESIGN 3.8).
            chosen.tags.drop(link.tags.size).forEach { FolderSql.addTag(d, saved.id, it.folderPath, it.source, it.createdAt, t, FolderOrigin.AUTO) }
            FolderSql.removeTagsEqualToMain(d, saved.id)
            FolderSql.deleteEmptyAuto(d)
            // Same transaction: the queue row goes, the AI row is queued. A crash in between repeats work, never loses a link.
            finishedPendingId?.let { d.delete("pending", "id = ?", arrayOf(it.toString())) }
            forAi?.let { enqueue(d, it.copy(linkId = saved.id), t) }
            saved
        }
    }

    override suspend fun addNew(links: List<LinkItem>): CopyResult = tx("links", "link_tags", "folders") { d, _ ->
        val t = now()
        var added = 0
        var already = 0
        val ids = ArrayList<Long>(links.size)
        for (link in links) {
            require(link.canonicalKey.isNotBlank()) { "canonicalKey must not be blank" }
            val known = LinkSql.one(d, "l.canonical_key = ?", link.canonicalKey) ?: LinkSql.one(d, "l.url = ?", link.url)
            if (known != null) {
                already++
                ids += known.id
                continue
            }
            val folder = FolderSql.resolve(d, link.category, link.socialApp, link.folderPath, t)
            val id = d.insertOrThrow("links", null, LinkSql.values(link, folder))
            link.tags.forEach { FolderSql.addTag(d, id, it.folderPath, it.source, it.createdAt, t) }
            FolderSql.removeTagsEqualToMain(d, id)
            added++
            ids += id
        }
        FolderSql.deleteEmptyAuto(d)
        CopyResult(added, already, ids.distinct())
    }

    override suspend fun mutate(id: Long, change: (LinkItem) -> LinkItem?): LinkItem? = tx("links", "link_tags", "folders") { d, _ ->
        val row = LinkSql.one(d, "l.id = ?", id.toString()) ?: return@tx null
        val changed = change(row) ?: return@tx row
        // Address, key and date change only through rekey and save.
        val wanted = changed.copy(id = row.id, url = row.url, canonicalKey = row.canonicalKey, createdAt = row.createdAt)
        if (wanted == row) return@tx row
        rewrite(d, wanted, row.tags, now())
        FolderSql.deleteEmptyAuto(d)
        LinkSql.one(d, "l.id = ?", id.toString())
    }

    override suspend fun rekey(id: Long, url: String, key: String): Long? {
        require(key.isNotBlank()) { "canonicalKey must not be blank" }
        return tx("links", "link_tags", "folders", "my_profile_links", "ai_queue") { d, gone ->
            val row = LinkSql.one(d, "l.id = ?", id.toString()) ?: return@tx null
            val others = LinkSql.query(d, "l.id <> ? AND (l.canonical_key = ? OR l.url = ?)", arrayOf(id.toString(), key, url))
            if (others.isEmpty()) {
                if (row.url != url || row.canonicalKey != key) {
                    d.execSQL("UPDATE links SET url = ?, canonical_key = ? WHERE id = ?", arrayOf<Any>(url, key, id))
                    if (row.canonicalKey != key) gone += row.canonicalKey
                }
                return@tx id
            }
            // PARITY B11: the oldest row stays; cart, order, price, tags and locks are merged by LinkMerge.
            val group = listOf(row) + others
            val keep = LinkMerge.mergeDuplicates(group)
            val t = now()
            for (other in group) {
                if (other.id == keep.id) continue
                d.execSQL("UPDATE OR IGNORE my_profile_links SET link_id = ? WHERE link_id = ?", arrayOf<Any>(keep.id, other.id))
                d.execSQL("UPDATE OR IGNORE ai_queue SET link_id = ? WHERE link_id = ?", arrayOf<Any>(keep.id, other.id))
                d.delete("links", "id = ?", arrayOf(other.id.toString())) // leftover duplicates and tag rows cascade
            }
            rewrite(d, keep.copy(url = url, canonicalKey = key), group.first { it.id == keep.id }.tags, t)
            FolderSql.deleteEmptyAuto(d)
            gone += group.map { it.canonicalKey }.toSet() - key
            keep.id
        }
    }

    // ---- user edits: only their own columns ----

    override suspend fun delete(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        tx("links", "link_tags", "folders", "my_profile_links", "ai_queue", "removed_links") { d, gone ->
            gone += RemovedSql.moveAway(d, ids, now())
            FolderSql.deleteEmptyAuto(d)
        }
    }

    override fun observeRemoved(): Flow<List<RemovedLink>> =
        db.observe("removed_links") { d -> RemovedSql.query(d).map { RemovedLink(it.link, it.removedAt) } }

    override suspend fun restore(ids: Collection<Long>): Int = withContext(NonCancellable) {
        val spare = ArrayList<String>()
        val count = tx("links", "link_tags", "folders", "my_profile_links", "removed_links") { d, _ ->
            spare.clear()
            val t = now()
            var back = 0
            val folders = HashMap<String, String>() // 20,000 links share a few folders
            ids.inChunks { marks, args ->
                for (row in RemovedSql.query(d, "id IN ($marks)", args)) {
                    val link = row.link
                    val again = LinkSql.one(d, "l.canonical_key = ?", link.canonicalKey) ?: LinkSql.one(d, "l.url = ?", link.url)
                    if (again == null) {
                        val folder = folders.getOrPut(link.folderPath) { FolderSql.resolve(d, link.category, link.socialApp, link.folderPath, t) }
                        d.insertOrThrow("links", null, LinkSql.values(link, folder).apply { put("id", link.id) })
                        for (tag in link.tags) {
                            val path = folders.getOrPut(tag.folderPath) { FolderSql.ensureTree(d, FolderNormalizer.normalizePath(tag.folderPath), t) }
                            FolderSql.insertTag(d, link.id, path, tag.source, tag.createdAt)
                        }
                    } else {
                        // Saved again meanwhile: that row stays and gets what only the removed one had.
                        rewrite(d, LinkMerge.mergeDuplicates(again, listOf(link)), again.tags, t, FolderOrigin.AUTO)
                        if (link.url != again.url) spare += link.url
                    }
                    for ((profile, addedAt) in row.profiles) {
                        d.execSQL(
                            "INSERT OR IGNORE INTO my_profile_links(profile_id, link_id, added_at) SELECT id, ?, ? FROM my_profiles WHERE id = ?",
                            arrayOf<Any>(again?.id ?: link.id, addedAt, profile),
                        )
                    }
                    d.delete("removed_links", "id = ?", arrayOf(link.id.toString()))
                    back++
                }
            }
            back
        }
        deleteFiles(spare)
        count
    }

    override suspend fun purgeRemoved(ids: Collection<Long>?) = withContext(NonCancellable) {
        val urls = tx("removed_links") { d, _ ->
            val files = ArrayList<String>()
            fun purge(where: String, args: Array<String>) {
                // Only files are read, so emptying 20,000 links stays quick.
                RemovedSql.query(d, "$where AND canonical_key LIKE '$KEPT%'", args).mapTo(files) { it.link.url }
                d.delete("removed_links", where, args)
            }
            if (ids == null) purge("1", emptyArray()) else ids.inChunks { marks, args -> purge("id IN ($marks)", args) }
            files.filter { LinkSql.one(d, "l.url = ?", it) == null }
        }
        deleteFiles(urls)
    }

    // shortcut: a crash between the commit and this leaves an unused file behind; add a sweep at start if that is ever seen.
    private suspend fun deleteFiles(urls: List<String>) = urls.filter { it.startsWith(KEPT) }.forEach { files.delete(it.removePrefix(KEPT)) }

    override suspend fun edit(id: Long, edit: LinkEdit): Outcome<Unit> = tx("links", "link_tags", "folders") { d, gone ->
        val row = LinkSql.one(d, "l.id = ?", id.toString()) ?: return@tx Outcome.Failed(Failure.NOT_FOUND)
        val t = now()
        val wanted = row.withEdit(edit, FolderSql.allPaths(d), t) ?: return@tx Outcome.Failed(Failure.INVALID_LINK)
        if (wanted == row) return@tx Outcome.Ok(Unit)
        if (LinkSql.taken(d, "canonical_key", wanted.canonicalKey, id) || LinkSql.taken(d, "url", wanted.url, id)) {
            return@tx Outcome.Failed(Failure.ALREADY_EXISTS)
        }
        rewrite(d, wanted, row.tags, t, FolderOrigin.AUTO)
        FolderSql.deleteEmptyAuto(d)
        if (wanted.canonicalKey != row.canonicalKey) gone += row.canonicalKey
        Outcome.Ok(Unit)
    }

    override suspend fun setFavourite(ids: Collection<Long>, on: Boolean) = edit(ids, "favourite = ?", if (on) 1 else 0)

    override suspend fun setSeen(ids: Collection<Long>, at: Long?) {
        if (ids.isEmpty()) return
        val values = ContentValues().apply { put("seen_at", at) }
        tx("links") { d, _ -> ids.inChunks { marks, args -> d.update("links", values, "id IN ($marks)", args) } }
    }

    override suspend fun moveToFolder(ids: Collection<Long>, path: String): Outcome<String> {
        val target = FolderNormalizer.normalizePath(path)
        if (target.isEmpty()) return Outcome.Failed(if (path.isBlank()) Failure.EMPTY_NAME else Failure.INVALID_NAME)
        if (ids.isEmpty()) return Outcome.Ok(target)
        return tx("links", "link_tags", "folders") { d, _ ->
            val t = now()
            // The user chose this folder, so it is no longer an automatic one (PARITY E04).
            val stored = FolderSql.ensureTree(d, target, t, FolderOrigin.USER)
            ids.inChunks { marks, args ->
                val values = ContentValues().apply {
                    put("folder_path", stored)
                    put("user_sorted", 1)
                    put("updated_at", t)
                }
                d.update("links", values, "id IN ($marks)", args)
                d.delete("link_tags", "link_id IN ($marks) AND folder_path = ?", args + stored)
            }
            FolderSql.deleteEmptyAuto(d)
            Outcome.Ok(stored)
        }
    }

    override suspend fun addTag(ids: Collection<Long>, path: String, source: TagSource): Outcome<String> {
        if (FolderNormalizer.normalizePath(path).isEmpty()) return Outcome.Failed(if (path.isBlank()) Failure.EMPTY_NAME else Failure.INVALID_NAME)
        return tx("links", "link_tags", "folders") { d, _ ->
            val t = now()
            val origin = if (source == TagSource.USER) FolderOrigin.USER else FolderOrigin.AUTO
            val stored = FolderSql.ensureTree(d, FolderNormalizer.normalizePath(path), t, origin)
            ids.distinct().forEach { FolderSql.insertTag(d, it, stored, source, t) }
            // A tag the user added is a placement; no updated_at (PARITY E11).
            if (source == TagSource.USER) ids.inChunks { marks, args -> d.execSQL("UPDATE links SET user_sorted = 1 WHERE id IN ($marks)", arrayOf<Any>(*args)) }
            FolderSql.deleteEmptyAuto(d)
            Outcome.Ok(stored)
        }
    }

    override suspend fun removeTag(ids: Collection<Long>, path: String) {
        val raw = path.trim().trimEnd('/')
        if (raw.isEmpty() || ids.isEmpty()) return
        val clean = FolderNormalizer.normalizePath(raw)
        tx("link_tags", "folders") { d, _ ->
            ids.inChunks { marks, args ->
                d.delete("link_tags", "link_id IN ($marks) AND folder_path = ?", args + raw)
                if (clean.isNotEmpty() && !clean.equals(raw, ignoreCase = true)) d.delete("link_tags", "link_id IN ($marks) AND folder_path = ?", args + clean)
            }
            FolderSql.deleteEmptyAuto(d)
        }
    }

    override suspend fun setTitle(id: Long, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        tx("links") { d, _ ->
            val values = ContentValues().apply {
                put("title", clean)
                put("title_locked", 1)
                put("updated_at", now())
            }
            d.update("links", values, "id = ?", arrayOf(id.toString()))
        }
    }

    override suspend fun setCategory(ids: Collection<Long>, category: LinkCategory) {
        if (ids.isEmpty()) return
        tx("links") { d, _ ->
            val product = category == LinkCategory.PRODUCT
            // A social link or a picture is never a product, so those rows stay as they are.
            val guard = if (product) " AND category <> 'SOCIAL' AND social_app IS NULL AND is_image = 0" else ""
            ids.inChunks { marks, args ->
                val sql = "UPDATE links SET category = ?, category_locked = 1, user_sorted = 1, updated_at = ?" +
                    (if (product) "" else ", in_cart = 0, is_order = 0, ordered_at = NULL") + " WHERE id IN ($marks)$guard"
                d.execSQL(sql, arrayOf<Any>(category.name, now(), *args))
            }
        }
    }

    override suspend fun setInCart(ids: Collection<Long>, inCart: Boolean) = edit(ids, "in_cart = ?", if (inCart) 1 else 0)

    override suspend fun markOrdered(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        tx("links") { d, _ ->
            val t = now()
            val values = ContentValues().apply {
                put("is_order", 1)
                put("in_cart", 0)
                put("ordered_at", t)
                put("updated_at", t)
            }
            ids.inChunks { marks, args -> d.update("links", values, "id IN ($marks)", args) }
        }
    }

    override suspend fun unmarkOrdered(ids: Collection<Long>) = edit(ids, "is_order = 0, ordered_at = NULL")

    /** `UPDATE links SET [set], updated_at = now WHERE id IN ids`. [args] are the values for the `?` in [set]. */
    private suspend fun edit(ids: Collection<Long>, set: String, vararg args: Any) {
        if (ids.isEmpty()) return
        tx("links") { d, _ ->
            val t = now()
            ids.inChunks { marks, idArgs -> d.execSQL("UPDATE links SET $set, updated_at = ? WHERE id IN ($marks)", arrayOf<Any>(*args, t, *idArgs)) }
        }
    }

    // ---- inside a transaction ----

    /**
     * One write transaction. Keys that [block] adds to the set are announced as deleted after the commit, and the caller
     * cannot cancel between the commit and the announcement.
     */
    private suspend fun <T> tx(vararg tables: String, block: (SQLiteDatabase, MutableSet<String>) -> T): T =
        withContext(NonCancellable) {
            val gone = HashSet<String>()
            val result = db.write(*tables) { d ->
                gone.clear() // never leave keys of a failed attempt behind
                block(d, gone)
            }
            deleted.announce(gone)
            result
        }

    /** Same rule as `AiStore.enqueue`: a link already waiting keeps its place and its attempts; only its text is refreshed. */
    private fun enqueue(d: SQLiteDatabase, item: AiItem, t: Long) {
        val input = AiQueueCodec.encode(item)
        val updated = d.update("ai_queue", ContentValues().apply { put("input", input) }, "link_id = ? AND job = ?", arrayOf(item.linkId.toString(), AiJob.SORT.name))
        if (updated == 0) {
            d.insertOrThrow(
                "ai_queue", null,
                ContentValues().apply { put("link_id", item.linkId); put("job", AiJob.SORT.name); put("input", input); put("added_at", t) },
            )
        }
    }

    /** Writes the whole [link] over its row, with its tags; [current] are the tag rows it has now. */
    private fun rewrite(d: SQLiteDatabase, link: LinkItem, current: List<LinkTag>, t: Long, tagOrigin: FolderOrigin? = null) {
        val folder = FolderSql.resolve(d, link.category, link.socialApp, link.folderPath, t)
        d.update("links", LinkSql.values(link.copy(updatedAt = t), folder), "id = ?", arrayOf(link.id.toString()))
        syncTags(d, link.id, link.tags, current, t, tagOrigin)
        FolderSql.removeTagsEqualToMain(d, link.id)
    }

    /**
     * Makes the tag rows of [id] equal [wanted]; [current] are the rows known to exist. Folders are ensured: a missing one gets
     * [origin], or by default the one that fits the tag's source.
     */
    private fun syncTags(d: SQLiteDatabase, id: Long, wanted: List<LinkTag>, current: List<LinkTag>, t: Long, origin: FolderOrigin? = null) {
        val want = wanted.distinctBy { it.folderPath.lowercase() }
        val keep = want.mapTo(HashSet()) { it.folderPath.lowercase() }
        current.filter { it.folderPath.lowercase() !in keep }.forEach { d.delete("link_tags", "link_id = ? AND folder_path = ?", arrayOf(id.toString(), it.folderPath)) }
        val have = current.mapTo(HashSet()) { it.folderPath.lowercase() }
        want.filter { it.folderPath.lowercase() !in have }.forEach {
            FolderSql.addTag(d, id, it.folderPath, it.source, it.createdAt, t, origin ?: if (it.source == TagSource.USER) FolderOrigin.USER else FolderOrigin.AUTO)
        }
    }

    private fun LinkItem.isIn(path: String, withSubfolders: Boolean): Boolean =
        folderPath.inside(path, withSubfolders) || tags.any { it.folderPath.inside(path, withSubfolders) }

    private fun String.inside(path: String, withSubfolders: Boolean) =
        equals(path, ignoreCase = true) || withSubfolders && startsWith("$path/", ignoreCase = true)

    private companion object {
        const val KEPT = "kept:"
    }
}
