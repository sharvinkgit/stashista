package com.stashista.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

enum class SaveSource { SHARE, OPEN_WITH, ADD_DIALOG, BROWSER, RECEIVED_LINK }

data class SaveRequest(
    val url: String, // may be free text; the pipeline extracts the link
    val source: SaveSource,
    val title: String? = null,
    val folderPath: String? = null, // chosen by the user: the link gets userSorted = true
)

sealed interface SaveResult {
    data object Queued : SaveResult // the row is already on disk when this is returned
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
)

interface PendingRepository {
    fun observeAll(): Flow<List<PendingLink>>
    fun observeCount(): Flow<Int>
    suspend fun next(excluding: Set<Long>): PendingLink? // oldest first
    suspend fun add(url: String, title: String?, folderPath: String?): Long
    suspend fun remove(id: Long)
    suspend fun markFailed(id: Long, error: Failure)
}
