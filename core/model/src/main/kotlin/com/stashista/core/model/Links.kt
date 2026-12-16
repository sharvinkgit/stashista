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
)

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
}

data class SavedLink(val id: Long, val isNew: Boolean)

interface LinkTools { // Settings tools
    suspend fun recheckCategories(): Outcome<Int>
}
