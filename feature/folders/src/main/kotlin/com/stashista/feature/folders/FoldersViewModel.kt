package com.stashista.feature.folders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderDeleteImpact
import com.stashista.core.model.FolderDeleteMode
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderTree
import com.stashista.core.model.OrganizeState
import com.stashista.core.model.Outcome
import com.stashista.core.ui.LinkAction
import kotlinx.coroutines.CancellationException
import com.stashista.core.model.CreatorRow
import com.stashista.core.model.CreatorSort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal enum class NoticeKind {
    ORGANIZED, CREATED, RENAMED, MOVED, DELETED, CREATE_FAILED, RENAME_FAILED, MOVE_FAILED, DELETE_FAILED, AI_OFF, BUSY, NOTHING,
}

/** D17: what the snackbar says after a folder change. [name] is the folder, [failure] the reason when it did not work. */
internal data class FolderNotice(val kind: NoticeKind, val name: String = "", val failure: Failure? = null, val result: OrganizeState? = null)

/** The library's folders for the Folders tab and the folder page. Every change goes through [AppServices]. */
internal class FoldersViewModel(private val services: AppServices) : ViewModel() {
    val source = services.folderSources.open(FolderSourceRef.Library)
    val abilities = source.abilities

    val problem = MutableStateFlow<Failure?>(null)
    val notice = MutableStateFlow<FolderNotice?>(null)
    val organize: StateFlow<OrganizeState> = services.organizer.state
    private val ops = LinkOps(services) { problem.value = it }

    val folders: StateFlow<List<String>> = services.folders.observeAll()
        .map { list -> list.map { it.path } }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** For the screens: which folders are creator folders, and the sibling names for the name dialogs. */
    val tree: StateFlow<FolderTree?> = source.observeTree()
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** J08: the screen saw a run end; say what it did. */
    fun organizeFinished(result: OrganizeState) { notice.value = FolderNotice(NoticeKind.ORGANIZED, result = result) }

    /** D31: photos of the first three creators of [platform] that have saved links, most followed first. */
    fun creatorImages(platform: String): Flow<List<String?>> =
        combine(services.creators.observeAll(), services.creators.observeSavedCounts()) { creators, counts ->
            val rows = creators.filter { it.platform.equals(platform, true) }.map { CreatorRow(it, counts[it.id] ?: 0) }.filter { it.saved > 0 }
            sortCreators(rows, CreatorSort.FOLLOWERS).take(3).map { it.creator.avatarUrl }
        }.catch { emit(emptyList()) }

    fun noticeShown() { notice.value = null }
    fun problemShown() { problem.value = null }

    suspend fun impact(path: String): FolderDeleteImpact = services.folders.deleteImpact(path)

    /** [done] gets the stored path, or null when it did not work. */
    fun create(parent: String?, name: String, done: (String?) -> Unit = {}) = change(NoticeKind.CREATED, NoticeKind.CREATE_FAILED, name, done) {
        services.folders.create(parent, name)
    }

    fun rename(path: String, name: String, done: (String?) -> Unit = {}) = change(NoticeKind.RENAMED, NoticeKind.RENAME_FAILED, name, done) {
        services.folders.rename(path, name)
    }

    fun move(path: String, parent: String?, done: (String?) -> Unit = {}) = change(NoticeKind.MOVED, NoticeKind.MOVE_FAILED, path.substringAfterLast('/'), done) {
        services.folders.move(path, parent)
    }

    fun delete(path: String, mode: FolderDeleteMode, done: (Boolean) -> Unit = {}) {
        launchSafely(onError = { done(false) }) {
            when (val result = services.folders.delete(path, mode)) {
                is Outcome.Ok -> { notice.value = FolderNotice(NoticeKind.DELETED, path.substringAfterLast('/')); done(true) }
                is Outcome.Failed -> { notice.value = FolderNotice(NoticeKind.DELETE_FAILED, failure = result.reason); done(false) }
            }
        }
    }

    /** J08: only links that were never sorted. [path] null = the whole library. */
    fun organize(path: String?) {
        if (!services.organizer.organizeNew(path)) notice.value = FolderNotice(NoticeKind.BUSY)
    }

    /** J09: every link in the folder, also sorted ones. Needs AI mode. */
    fun sendFolderToAi(path: String) = launchSafely {
        if (!services.ai.ready.first()) { notice.value = FolderNotice(NoticeKind.AI_OFF); return@launchSafely }
        val ids = source.observeLinks(path).first().map { it.id }
        when {
            ids.isEmpty() -> notice.value = FolderNotice(NoticeKind.NOTHING)
            !services.organizer.sendToAi(ids) -> notice.value = FolderNotice(NoticeKind.BUSY)
        }
    }

    fun perform(action: LinkAction, ids: Set<Long>, tag: String? = null) = launchSafely { ops.perform(action, ids, tag) }
    fun editTitle(id: Long, title: String) = launchSafely { ops.editTitle(id, title) }
    fun move(ids: Set<Long>, path: String) = launchSafely { ops.move(ids, path) }
    fun addToFolders(ids: Set<Long>, paths: Set<String>) = launchSafely { ops.addToFolders(ids, paths) }

    private fun change(ok: NoticeKind, bad: NoticeKind, name: String, done: (String?) -> Unit, block: suspend () -> Outcome<String>) {
        launchSafely(onError = { done(null) }) {
            when (val result = block()) {
                is Outcome.Ok -> { notice.value = FolderNotice(ok, name); done(result.value) }
                is Outcome.Failed -> { notice.value = FolderNotice(bad, failure = result.reason); done(null) }
            }
        }
    }

    /** A storage error becomes a message, a cancel stays a cancel. */
    private fun launchSafely(onError: () -> Unit = {}, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem.value = Failure.STORAGE
                onError()
            }
        }
    }
}
