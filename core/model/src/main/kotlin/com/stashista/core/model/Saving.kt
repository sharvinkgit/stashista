package com.stashista.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow

enum class SaveSource { SHARE, OPEN_WITH, ADD_DIALOG, BROWSER, RECEIVED_LINK }

/** What the user chose while saving. [category] is set by "Change" in the Add sheet and locks the category. */
data class SaveExtras(
    val tags: List<String> = emptyList(), // tag names, not folder paths
    val creatorName: String? = null,
    val price: String? = null,
    val brand: String? = null,
    val category: LinkCategory? = null,
) {
    /** Adds a later choice: tags are joined (case is ignored), other values are replaced when [later] has one. */
    operator fun plus(later: SaveExtras) = SaveExtras(
        tags = (tags + later.tags).distinctBy { it.lowercase() },
        creatorName = later.creatorName ?: creatorName,
        price = later.price ?: price,
        brand = later.brand ?: brand,
        category = later.category ?: category,
    )
}

data class SaveRequest(
    val url: String, // may be free text; the pipeline extracts the link
    val source: SaveSource,
    val title: String? = null,
    val folderPath: String? = null, // chosen by the user: the link gets userSorted = true
    val extras: SaveExtras = SaveExtras(),
)

sealed interface SaveResult {
    data object Queued : SaveResult // the row is already on disk when this is returned
    data class Saved(val linkId: Long) : SaveResult // only from saveItem: no queue
    data class AlreadySaved(val linkId: Long, val title: String) : SaveResult
    data object AlreadyWaiting : SaveResult
    data object NotALink : SaveResult
    data class Failed(val reason: Failure) : SaveResult
}

data class ProcessingState(
    val running: Boolean = false,
    val current: Int = 0,
    val total: Int = 0,
    val notice: ProcessingNotice? = null,
)

sealed interface ProcessingNotice { // shown once; [id] makes two equal notices different
    val id: Long
    data class Done(override val id: Long, val saved: Int, val stillWaiting: Int) : ProcessingNotice
    data class AlreadySaved(override val id: Long, val title: String) : ProcessingNotice
    data class Stopped(override val id: Long, val reason: Failure) : ProcessingNotice
}

/** What one look at a page found; null = not found. */
data class LinkPeek(
    val title: String? = null,
    val imageUrl: String? = null,
    val creatorName: String? = null,
    val price: String? = null,
    val brand: String? = null,
    val durationSec: Int? = null,
)

/** A phone number, email, place or file to save. [fileSource] is a content:// address, for FILE only. */
data class ItemDraft(
    val kind: LinkKind,
    val title: String,
    val detail: String,
    val tags: List<String>,
    val fileSource: String? = null,
)

data class KeptFile(val id: String, val name: String, val mime: String, val size: Long, val sha256: String)

/** For opening or sharing a kept file: [uri] is a content:// address; the receiver needs a read grant. */
data class KeptFileRef(val name: String, val mime: String, val uri: String)

/** The app's own copies of saved files. Implemented in :core:data (T5-06); wired by AppContainer, not part of AppServices. */
interface FileKeeper {
    suspend fun keep(source: String): Outcome<KeptFile> // TOO_LARGE above 25 MB, counted while copying
    suspend fun delete(id: String) // called by purgeRemoved, after commit
    fun find(id: String): KeptFileRef? // null = gone; one quick look in a folder; [id] is the part after "kept:"
}

interface SavePipeline {
    val state: StateFlow<ProcessingState>
    suspend fun submit(request: SaveRequest): SaveResult
    fun processNow(): Boolean // Sync button; false when running or tapped again within 800 ms
    suspend fun reprocess(id: Long): Outcome<Unit>
    /**
     * Copies rows that already have their details (saved profile, import preview).
     * Duplicate check, no page reads, no AI.
     */
    suspend fun copyIntoLibrary(source: FolderSource, linkIds: Set<Long>, folderPath: String?): CopyResult
    /**
     * Undo of a save started at [since]: removes the waiting row for [url] (normalised the same way as submit), or deletes
     * the link with that key if it was created at or after [since]. An older link is never deleted. True = something removed.
     */
    suspend fun cancel(url: String, since: Long): Boolean

    /** The user asked: one page, at most 10 s. Kept 10 minutes, so the worker does not read it again. */
    suspend fun peek(url: String): Outcome<LinkPeek>
    /** Adds to the waiting row for [url], else to the link created at or after [since]. False = neither was found. */
    suspend fun addExtras(url: String, since: Long, extras: SaveExtras): Boolean
    suspend fun saveItem(draft: ItemDraft): SaveResult // Saved, AlreadySaved or Failed; no queue
}

data class CopyResult(
    val added: Int,
    val alreadySaved: Int,
    val linkIds: List<Long>, // library IDs of both kinds, for "add to a profile"
)

data class PendingLink(
    val id: Long,
    val url: String,
    val title: String?,
    val folderPath: String?,
    val addedAt: Long,
    val attempts: Int,
    val lastError: Failure?,
    val extras: SaveExtras = SaveExtras(),
)

interface PendingRepository {
    fun observeAll(): Flow<List<PendingLink>>
    fun observeCount(): Flow<Int>
    suspend fun next(excluding: Set<Long>): PendingLink? // oldest first
    suspend fun add(url: String, title: String?, folderPath: String?): Long
    suspend fun remove(id: Long)
    suspend fun markFailed(id: Long, error: Failure)
    /** One transaction: [SaveExtras.plus] on the waiting row for [url]. False = no such row (any more). */
    suspend fun addExtras(url: String, extras: SaveExtras): Boolean

    /** Is a link with this [CanonicalKeys] key waiting? Asked for every saved link, so a large queue needs a quick answer. */
    suspend fun hasKey(key: String): Boolean = observeAll().first().any { CanonicalKeys.keyOf(it.url) == key }

    /** The waiting row, or null when it is gone. */
    suspend fun get(id: Long): PendingLink? = observeAll().first().find { it.id == id }
}
