package com.stashista.feature.folders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.AppSettings
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.mayUseAi
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderDeleteImpact
import com.stashista.core.model.FolderDeleteMode
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderTree
import com.stashista.core.model.OrganizeState
import com.stashista.core.model.Outcome
import kotlinx.coroutines.CancellationException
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

/** [send] null = organize the never-sorted links below [path]; else send these ids. [goingOut] 0 = nothing leaves the phone. */
internal data class SortQuestion(val path: String?, val send: List<Long>?, val goingOut: Int, val companies: List<String>)

/** The library's folders for the Folders tab and the folder page. Every change goes through [AppServices]. */
internal class FoldersViewModel(private val services: AppServices) : ViewModel() {
    val source = services.folderSources.open(FolderSourceRef.Library)
    val abilities = source.abilities

    val problem = MutableStateFlow<Failure?>(null)
    val notice = MutableStateFlow<FolderNotice?>(null)
    val organize: StateFlow<OrganizeState> = services.organizer.state

    val folders: StateFlow<List<String>> = services.folders.observeAll()
        .map { list -> list.map { it.path } }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** How many collections the person has made: decides which menu entries show. */
    val collections: StateFlow<Int> = services.profiles.observeMine()
        .map { it.size }
        .catch { emit(0) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** For the screens: which folders are creator folders, and the sibling names for the name dialogs. */
    val tree: StateFlow<FolderTree?> = source.observeTree()
        .catch { }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** J08: the screen saw a run end; say what it did. */
    fun organizeFinished(result: OrganizeState) { notice.value = FolderNotice(NoticeKind.ORGANIZED, result = result) }

    /** D31: photos of the first three creators of [platform] that have saved links, most followed first. */
    fun creatorImages(platform: String): Flow<List<String?>> =
        combine(services.creators.observeAll(), services.creators.observeSavedCounts()) { creators, counts ->
            creators.filter { it.platform.equals(platform, true) && (counts[it.id] ?: 0) > 0 }
                .sortedByDescending { it.followers ?: -1 }.take(3).map { it.avatarUrl }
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

    /** The question that is open before a sorting run. Nothing is sent until [confirm]. */
    val question = MutableStateFlow<SortQuestion?>(null)

    /** J08: only links that were never sorted. [path] null = the whole library. */
    fun organize(path: String?) = launchSafely {
        if (organize.value.running) { notice.value = FolderNotice(NoticeKind.BUSY); return@launchSafely }
        val goingOut = if (services.ai.ready.first()) goingOut(services.links.unsortedIds(path)) else 0
        question.value = SortQuestion(path, null, goingOut, companies())
    }

    /** J09: every link in the folder, also sorted ones. Needs AI mode. */
    fun sendFolderToAi(path: String) = launchSafely {
        if (!services.ai.ready.first()) { notice.value = FolderNotice(NoticeKind.AI_OFF); return@launchSafely }
        val ids = source.observeLinks(path).first().map { it.id }
        val goingOut = goingOut(ids)
        if (goingOut == 0) notice.value = FolderNotice(NoticeKind.NOTHING)
        else question.value = SortQuestion(path, ids, goingOut, companies())
    }

    /** [onPhone]: the person chose the rules on this phone although AI is ready. */
    fun confirm(onPhone: Boolean = false) {
        val asked = question.value ?: return
        question.value = null
        val started = asked.send?.let { services.organizer.sendToAi(it) } ?: services.organizer.organizeNew(asked.path, useAi = asked.goingOut > 0 && !onPhone)
        if (!started) notice.value = FolderNotice(NoticeKind.BUSY)
    }

    fun cancelQuestion() { question.value = null }

    /** The same rule as the organizer's: phone numbers, emails, places and files never go to AI. */
    private suspend fun goingOut(ids: List<Long>): Int = ids.count { id ->
        val link = services.links.get(id)
        link != null && (link.kind == LinkKind.LINK || link.kind == LinkKind.MAP && link.url.startsWith("https://"))
    }

    private fun companies(): List<String> {
        val settings = services.settings.settings.value ?: AppSettings()
        return services.ai.keyChoices.flatMap { it.companies }.distinct().filter { settings.mayUseAi(listOf(it)) }
    }

    /** Opens the page, map, dialler, email or file, and marks it as read. */
    fun open(link: LinkItem) = launchSafely {
        val outcome = services.opener.openItem(link)
        if (outcome is Outcome.Failed) problem.value = outcome.reason
        else services.links.setSeen(listOf(link.id), System.currentTimeMillis())
    }

    fun favourite(link: LinkItem) = launchSafely { services.links.setFavourite(listOf(link.id), !link.favourite) }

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
