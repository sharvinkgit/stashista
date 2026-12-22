package com.stashista.core.model.fake

import com.stashista.core.model.AiJob
import com.stashista.core.model.AiItem
import com.stashista.core.model.AiStore
import com.stashista.core.model.CopyResult
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkEdit
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkMerge
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.LinkTag
import com.stashista.core.model.Outcome
import com.stashista.core.model.PendingRepository
import com.stashista.core.model.RemovedLink
import com.stashista.core.model.SavedLink
import com.stashista.core.model.TagSource
import com.stashista.core.model.allFolderPaths
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * Links in memory. Every change runs under one lock, so it is atomic; IDs are never reused.
 * Not modelled: folder rows (see [FakeFolderRepository]), clean-up of empty AUTO folders, and the field merge of
 * [rekey] (`LinkMerge`, P1-03): the older row is kept as it is, with the new address.
 * Removed links keep their kept files. Tag names need `TagNames`, so [edit] and saving with tags work from T5-05b on.
 * [save] keeps what PARITY E09 lists, without the v1.2 rule that a social link may leave a locked category.
 */
class FakeLinkRepository(
    private val pending: PendingRepository? = null,
    private val aiStore: AiStore? = null,
    private val now: () -> Long = System::currentTimeMillis,
) : LinkRepository {
    private val lock = Any()
    private var lastId = 0L
    private val rows = MutableStateFlow<List<LinkItem>>(emptyList())
    private val removed = MutableStateFlow<List<RemovedLink>>(emptyList())
    private val deleted = MutableSharedFlow<Set<String>>()

    /** The whole library, newest first. */
    val all: StateFlow<List<LinkItem>> get() = rows

    /** Changes rows in one step, for [FakeFolderRepository] and for test set-up. Emits the keys that disappeared. */
    suspend fun update(change: (List<LinkItem>) -> List<LinkItem>) {
        write { change(it) to Unit }
    }

    private suspend fun <T> write(change: (List<LinkItem>) -> Pair<List<LinkItem>, T>): T {
        val (gone, result) = synchronized(lock) {
            val before = rows.value
            val (after, result) = change(before)
            rows.value = after.map { it.cleanTags() }.sortedWith(NEWEST_FIRST)
            val kept = rows.value.mapTo(HashSet()) { it.canonicalKey }
            before.map { it.canonicalKey }.filterNot { it in kept }.toSet() to result
        }
        if (gone.isNotEmpty()) deleted.emit(gone)
        return result
    }

    private suspend fun edit(ids: Collection<Long>, change: (LinkItem) -> LinkItem) =
        write { list -> list.map { if (it.id in ids) change(it) else it } to Unit }

    private fun select(filter: (List<LinkItem>) -> List<LinkItem>): Flow<List<LinkItem>> =
        rows.map(filter).distinctUntilChanged()

    override fun observeAll(): Flow<List<LinkItem>> = rows
    override fun observeProducts() = select { l -> l.filter { it.category == LinkCategory.PRODUCT && !it.isOrder } }
    override fun observeNonProducts() = select { l -> l.filter { it.category != LinkCategory.PRODUCT } }
    override fun observeCart() = select { l -> l.filter { it.inCart && !it.isOrder } }
    override fun observeOrders() = select { l -> l.filter { it.isOrder }.sortedByDescending { it.orderedAt } }
    override fun observeByFolder(path: String, withSubfolders: Boolean) =
        select { l -> l.filter { it.isIn(path, withSubfolders) } }
    override fun observeByCreators(creatorIds: Set<String>) = select { l -> l.filter { it.creatorId in creatorIds } }
    override val deletedKeys: Flow<Set<String>> = deleted

    override suspend fun get(id: Long) = rows.value.find { it.id == id }
    override suspend fun findByKey(key: String) = rows.value.find { it.canonicalKey == key }
    override suspend fun findByUrl(url: String) = rows.value.find { it.url == url }
    override suspend fun keys() = rows.value.associate { it.canonicalKey to it.id }
    override suspend fun unsortedIds(folderPath: String?) = rows.value
        .filter { it.aiSortedAt == null && !it.userSorted && (folderPath == null || it.isIn(folderPath)) }
        .map { it.id }

    override suspend fun save(link: LinkItem, finishedPendingId: Long?, forAi: AiItem?): SavedLink {
        require(link.canonicalKey.isNotBlank()) { "canonicalKey must not be blank" }
        val extras = finishedPendingId?.let { id -> pending?.observeAll()?.first()?.find { it.id == id }?.extras }
        val saved = write { list ->
            fun LinkItem.withChoices() = if (extras == null) this else withExtras(extras, list.flatMap { it.allFolderPaths }, now())
            val old = list.find { it.canonicalKey == link.canonicalKey || it.url == link.url }
            if (old == null) {
                val row = link.copy(id = ++lastId).withChoices()
                list + row to SavedLink(row.id, isNew = true)
            } else {
                val row = link.copy(
                    id = old.id,
                    createdAt = old.createdAt,
                    updatedAt = now(),
                    inCart = old.inCart,
                    isOrder = old.isOrder,
                    orderedAt = old.orderedAt,
                    title = if (old.titleLocked) old.title else link.title,
                    titleLocked = old.titleLocked || link.titleLocked,
                    category = if (old.categoryLocked) old.category else link.category,
                    categoryLocked = old.categoryLocked || link.categoryLocked,
                    folderPath = if (old.userSorted) old.folderPath else link.folderPath,
                    userSorted = old.userSorted || link.userSorted,
                    tags = old.tags + link.tags,
                    detail = link.detail.ifBlank { old.detail },
                    favourite = old.favourite || link.favourite,
                    seenAt = listOfNotNull(old.seenAt, link.seenAt).maxOrNull(),
                    durationSec = link.durationSec ?: old.durationSec,
                    brand = link.brand ?: old.brand,
                    creatorName = link.creatorName ?: old.creatorName,
                ).withChoices()
                list.map { if (it.id == old.id) row else it } to SavedLink(row.id, isNew = false)
            }
        }
        finishedPendingId?.let { pending?.remove(it) }
        forAi?.let { aiStore?.enqueue(it.copy(linkId = saved.id), AiJob.SORT) }
        return saved
    }

    override suspend fun addNew(links: List<LinkItem>): CopyResult = write { list ->
        val byKey = list.associateTo(HashMap()) { it.canonicalKey to it.id }
        val added = mutableListOf<LinkItem>()
        var already = 0
        val ids = links.map { link ->
            byKey[link.canonicalKey]?.also { already++ } ?: link.copy(id = ++lastId).also {
                added += it
                byKey[it.canonicalKey] = it.id
            }.id
        }
        list + added to CopyResult(added.size, already, ids.distinct())
    }

    override suspend fun mutate(id: Long, change: (LinkItem) -> LinkItem?): LinkItem? = write { list ->
        val row = list.find { it.id == id } ?: return@write list to null
        // Address and key change only through rekey.
        val new = change(row)?.copy(id = row.id, url = row.url, canonicalKey = row.canonicalKey)?.cleanTags()
            ?: return@write list to row
        list.map { if (it.id == id) new else it } to new
    }

    override suspend fun rekey(id: Long, url: String, key: String): Long? = write { list ->
        val row = list.find { it.id == id } ?: return@write list to null
        val other = list.find { it.id != id && (it.canonicalKey == key || it.url == url) }
        val keep = if (other == null || NEWEST_FIRST.compare(row, other) > 0) row else other
        val drop = if (keep === row) other else row
        val kept = keep.copy(url = url, canonicalKey = key)
        list.filter { it.id != drop?.id }.map { if (it.id == keep.id) kept else it } to keep.id
    }

    override suspend fun delete(ids: Collection<Long>) {
        write { list ->
            val (gone, staying) = list.partition { it.id in ids }
            val time = now()
            removed.update { old -> gone.map { RemovedLink(it, time) } + old }
            staying to Unit
        }
    }

    override fun observeRemoved(): Flow<List<RemovedLink>> = removed

    override suspend fun restore(ids: Collection<Long>): Int = write { list ->
        val back = removed.value.map { it.link }.filter { it.id in ids }
        removed.update { old -> old.filterNot { it.link.id in ids } }
        val after = back.fold(list) { rows, link ->
            val again = rows.find { it.canonicalKey == link.canonicalKey }
            if (again == null) {
                rows + link
            } else {
                rows - again + LinkMerge.mergeDuplicates(listOf(link, again)).copy(id = again.id)
            }
        }
        after to back.size
    }

    override suspend fun purgeRemoved(ids: Collection<Long>?) =
        removed.update { old -> if (ids == null) emptyList() else old.filterNot { it.link.id in ids } }

    override suspend fun setFavourite(ids: Collection<Long>, on: Boolean) =
        edit(ids) { it.copy(favourite = on, updatedAt = now()) }

    override suspend fun setSeen(ids: Collection<Long>, at: Long?) = edit(ids) { it.copy(seenAt = at) }

    override suspend fun edit(id: Long, edit: LinkEdit): Outcome<Unit> = write { list ->
        val old = list.find { it.id == id } ?: return@write list to Outcome.Failed(Failure.NOT_FOUND)
        val title = edit.title.trim().ifEmpty { old.title }
        val new = old.copy(
            title = title,
            titleLocked = old.titleLocked || title != old.title,
            detail = edit.detail,
            creatorName = edit.creatorName,
            price = edit.price,
            priceApprox = old.priceApprox && edit.price == old.price,
            brand = edit.brand,
            updatedAt = now(),
        ).withTagNames(edit.tags, list.flatMap { it.allFolderPaths }, now())
        list.map { if (it.id == id) new else it } to Outcome.Ok(Unit)
    }

    override suspend fun moveToFolder(ids: Collection<Long>, path: String): Outcome<String> {
        val target = path.trim().trim('/')
        if (target.isEmpty()) return Outcome.Failed(Failure.EMPTY_NAME)
        edit(ids) { it.copy(folderPath = target, userSorted = true, updatedAt = now()) }
        return Outcome.Ok(target)
    }

    override suspend fun addTag(ids: Collection<Long>, path: String, source: TagSource): Outcome<String> {
        val target = path.trim().trim('/')
        if (target.isEmpty()) return Outcome.Failed(Failure.EMPTY_NAME)
        val time = now()
        edit(ids) {
            it.copy(tags = it.tags + LinkTag(target, source, time), userSorted = it.userSorted || source == TagSource.USER)
        }
        return Outcome.Ok(target)
    }

    override suspend fun removeTag(ids: Collection<Long>, path: String) =
        edit(ids) { link -> link.copy(tags = link.tags.filterNot { it.folderPath.equals(path, true) }) }

    override suspend fun setTitle(id: Long, title: String) {
        if (title.isBlank()) return
        edit(listOf(id)) { it.copy(title = title.trim(), titleLocked = true, updatedAt = now()) }
    }

    override suspend fun setCategory(ids: Collection<Long>, category: LinkCategory) = edit(ids) {
        val product = category == LinkCategory.PRODUCT
        it.copy(
            category = category,
            categoryLocked = true,
            inCart = it.inCart && product,
            isOrder = it.isOrder && product,
            orderedAt = it.orderedAt.takeIf { product },
            updatedAt = now(),
        )
    }

    override suspend fun setInCart(ids: Collection<Long>, inCart: Boolean) =
        edit(ids) { it.copy(inCart = inCart, updatedAt = now()) }

    override suspend fun markOrdered(ids: Collection<Long>) {
        val time = now()
        edit(ids) { it.copy(isOrder = true, inCart = false, orderedAt = time, updatedAt = time) }
    }

    override suspend fun unmarkOrdered(ids: Collection<Long>) =
        edit(ids) { it.copy(isOrder = false, orderedAt = null, updatedAt = now()) }

    private companion object {
        val NEWEST_FIRST = compareByDescending<LinkItem> { it.createdAt }.thenByDescending { it.id }
    }
}
