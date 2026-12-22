package com.stashista.core.model

import kotlinx.coroutines.flow.Flow

/** High level classification of a saved link. Strictly exclusive. (v1.2) */
enum class LinkCategory {
    /** Shopping item: price detected, product-like URL, or AI says product. Never social. */
    PRODUCT,
    /** General (non-product, non-social) web page. */
    WEBSITE,
    /** Link to a social network (Instagram, YouTube, X, ...). Never a product. */
    SOCIAL;

    companion object {
        fun fromName(name: String?): LinkCategory =
            entries.firstOrNull { it.name == name } ?: WEBSITE
    }
}

/** What a saved thing is. Everything except LINK and web maps is never fetched, never sent to AI and never opened in the browser. */
enum class LinkKind {
    LINK, MAP, PHONE, EMAIL, FILE;

    companion object {
        fun fromName(name: String?): LinkKind = entries.firstOrNull { it.name == name } ?: LINK
    }
}

/** Who added a tag. (v1.2) */
enum class TagSource {
    USER, AI, RULE;

    companion object {
        fun fromName(name: String?): TagSource = entries.firstOrNull { it.name == name } ?: RULE
    }
}

data class LinkTag(val folderPath: String, val source: TagSource, val createdAt: Long)

data class LinkItem(
    val id: Long = 0, // library > 0; snapshot and preview rows are negative (section 4.6)
    val url: String,
    val canonicalKey: String, // never blank
    val title: String,
    val description: String = "",
    val imageUrl: String? = null,
    val faviconUrl: String? = null,
    val domain: String, // the real host, shown as a site name by SiteNames
    val category: LinkCategory,
    val folderPath: String, // main folder
    val tags: List<LinkTag> = emptyList(), // never contains the main folder
    val socialApp: String? = null,
    val creatorId: String? = null,
    val isImage: Boolean = false,
    val price: String? = null, // display text as in v1.2, for example "₹1,299"
    val originalPrice: String? = null,
    val priceApprox: Boolean = false, // new: AI value not found in the page, shown with "~"
    val soldOut: Boolean = false,
    val inCart: Boolean = false,
    val isOrder: Boolean = false,
    val orderedAt: Long? = null,
    val categoryLocked: Boolean = false,
    val titleLocked: Boolean = false,
    val userSorted: Boolean = false,
    val aiSortedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val kind: LinkKind = LinkKind.LINK,
    val detail: String = "", // address, number, email or "PDF, 2 MB"
    val favourite: Boolean = false,
    val seenAt: Long? = null, // null = not watched / not read
    val durationSec: Int? = null, // null = length not known
    val brand: String? = null,
    val creatorName: String? = null, // typed by the user; wins over creatorId
)

/** Everything the Edit sheet can change; null clears a value. [tags] are tag names (`TagNames`), not folder paths. */
data class LinkEdit(
    val title: String,
    val detail: String,
    val creatorName: String?,
    val price: String?,
    val brand: String?,
    val tags: Set<String>,
)

data class RemovedLink(val link: LinkItem, val removedAt: Long)

interface LinkRepository {
    /** Newest first. All other lists are filtered from this one shared list: one query per change, not one per tab. */
    fun observeAll(): Flow<List<LinkItem>>
    fun observeProducts(): Flow<List<LinkItem>> // PRODUCT and not ordered
    fun observeNonProducts(): Flow<List<LinkItem>>
    fun observeCart(): Flow<List<LinkItem>>
    fun observeOrders(): Flow<List<LinkItem>> // newest order first
    fun observeByFolder(path: String, withSubfolders: Boolean = true): Flow<List<LinkItem>>
    fun observeByCreators(creatorIds: Set<String>): Flow<List<LinkItem>>
    /** Keys of deleted links, sent after commit. Feeds DuplicateGuard. */
    val deletedKeys: Flow<Set<String>>

    suspend fun get(id: Long): LinkItem?
    suspend fun findByKey(key: String): LinkItem?
    suspend fun findByUrl(url: String): LinkItem?
    suspend fun keys(): Map<String, Long> // canonical key to ID, for warm-up
    suspend fun unsortedIds(folderPath: String? = null): List<Long>
    /**
     * v1.2 `upsert` (PARITY E09). In the same transaction: deletes queue row [finishedPendingId] and queues [forAi]
     * under the new ID.
     */
    suspend fun save(link: LinkItem, finishedPendingId: Long? = null, forAi: AiItem? = null): SavedLink
    /** Copying many links: skips known keys, one transaction. Call with at most 500 at a time. */
    suspend fun addNew(links: List<LinkItem>): CopyResult
    /**
     * Reads, changes and writes in one transaction. [change] must be quick and pure (PLAN section 3).
     * Null from [change] = no change. Returns the stored row, or null if gone.
     */
    suspend fun mutate(id: Long, change: (LinkItem) -> LinkItem?): LinkItem?
    /**
     * Gives a link a new URL and key. If the key belongs to another link, both are merged (PARITY B11):
     * profile links and AI queue rows are moved to the ID that stays, in the same transaction. Returns that ID.
     */
    suspend fun rekey(id: Long, url: String, key: String): Long?

    // User edits. They work on several links at once, for multi-select.
    /** From T5-06 the rows move to "Recently removed" in the same transaction. [rekey] and duplicate merges still delete for real. */
    suspend fun delete(ids: Collection<Long>)
    suspend fun moveToFolder(ids: Collection<Long>, path: String): Outcome<String>
    suspend fun addTag(ids: Collection<Long>, path: String, source: TagSource): Outcome<String>
    suspend fun removeTag(ids: Collection<Long>, path: String)
    suspend fun setTitle(id: Long, title: String) // locks the title; blank = ignored
    /** Locks the category; leaves cart and orders if not a product. */
    suspend fun setCategory(ids: Collection<Long>, category: LinkCategory)
    suspend fun setInCart(ids: Collection<Long>, inCart: Boolean)
    suspend fun markOrdered(ids: Collection<Long>)
    suspend fun unmarkOrdered(ids: Collection<Long>)

    // Version 2 of the database. T5-06 implements these and removes the default bodies.
    suspend fun setFavourite(ids: Collection<Long>, on: Boolean): Unit = TODO("T5-06") // sets updatedAt
    suspend fun setSeen(ids: Collection<Long>, at: Long?): Unit = TODO("T5-06") // does not set updatedAt
    /** One transaction. A changed title is locked, a blank one is ignored. */
    suspend fun edit(id: Long, edit: LinkEdit): Outcome<Unit> = TODO("T5-06")
    fun observeRemoved(): Flow<List<RemovedLink>> = TODO("T5-06") // newest first
    /** Back under the old IDs; joined with a row that has the same key by now (that row's ID stays). Returns how many. */
    suspend fun restore(ids: Collection<Long>): Int = TODO("T5-06")
    suspend fun purgeRemoved(ids: Collection<Long>? = null): Unit = TODO("T5-06") // null = all; for ever
}

data class SavedLink(val id: Long, val isNew: Boolean)

interface LinkTools { // Settings tools
    suspend fun recheckCategories(): Outcome<Int>
}
