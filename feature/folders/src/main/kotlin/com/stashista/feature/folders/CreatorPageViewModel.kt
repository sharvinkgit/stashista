package com.stashista.feature.folders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Creator
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.SelectionState
import com.stashista.core.ui.LinkAction
import com.stashista.core.ui.asLoad
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** I10: stored data older than this is refreshed when the page opens. */
internal const val PROFILE_STALE_MILLIS = 7L * 24 * 60 * 60 * 1000

/** [creator] is Ready(null) when there is no stored row: the page still shows the handle from the ID. */
internal data class CreatorPage(val creator: Load<Creator?> = Load.Loading, val posts: Load<List<LinkItem>> = Load.Loading)

internal class CreatorPageViewModel(
    private val services: AppServices,
    val creatorId: String,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val reload = MutableStateFlow(0)

    /** Null = not selecting. */
    val selection = MutableStateFlow<SelectionState?>(null)
    val problem = MutableStateFlow<Failure?>(null)
    val abilities = services.folderSources.open(FolderSourceRef.Library).abilities
    private val ops = LinkOps(services) { problem.value = it }

    val folders: StateFlow<List<String>> = services.folders.observeAll()
        .map { list -> list.map { it.path } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val page: StateFlow<CreatorPage> = reload.flatMapLatest {
        combine(
            services.creators.observeAll().map { list -> list.firstOrNull { it.id == creatorId } }.asLoad(),
            services.links.observeByCreators(setOf(creatorId)).asLoad(),
            ::CreatorPage,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CreatorPage())

    init {
        // A missing photo or count, or data older than 7 days: ask the service, which is throttled and never uses AI.
        viewModelScope.launch {
            val stored = try { services.creators.get(creatorId) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            if (stored != null && (stored.avatarUrl.isNullOrBlank() || stored.followers == null || now() - stored.updatedAt > PROFILE_STALE_MILLIS)) {
                services.creatorService.refreshSoon(listOf(creatorId))
            }
        }
    }

    fun retry() { reload.value++ }
    fun problemShown() { problem.value = null }
    fun startSelecting() { selection.value = SelectionState() }
    fun setSelection(selection: SelectionState) { this.selection.value = selection }
    fun stopSelecting() { selection.value = null }

    fun openProfile(url: String) { ops.check(services.opener.open(url)) }
    fun shareProfile(url: String, name: String) { ops.check(services.opener.sharePlain(url, name)) }

    fun perform(action: LinkAction, ids: Set<Long>) = launchSafely { ops.perform(action, ids) }
    fun editTitle(id: Long, title: String) = launchSafely { ops.editTitle(id, title) }
    fun move(ids: Set<Long>, path: String) = launchSafely { ops.move(ids, path) }
    fun addToFolders(ids: Set<Long>, paths: Set<String>) = launchSafely { ops.addToFolders(ids, paths) }

    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem.value = Failure.STORAGE
            }
        }
    }
}
