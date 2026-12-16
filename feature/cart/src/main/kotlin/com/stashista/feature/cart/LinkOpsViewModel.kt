package com.stashista.feature.cart

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.OpenWith
import com.stashista.core.model.Outcome
import com.stashista.core.model.SelectionState
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.TagSource
import com.stashista.core.ui.LinkAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the long-press menu, the selection bar and the folder dialog ask for; shared by Cart and Orders. */
internal interface LinkOps {
    fun retry()
    fun perform(action: LinkAction, ids: Set<Long>)
    fun editTitle(id: Long, title: String)
    fun move(ids: Set<Long>, path: String)
    fun addToFolders(ids: Set<Long>, paths: Set<String>)
    fun createFolder(path: String)
    fun startSelecting()
    fun setSelection(selection: SelectionState)
    fun stopSelecting()
    fun problemShown()
}

/** Selection (kept across process death), the message to show, folders and every link action. */
internal abstract class LinkOpsViewModel(
    protected val services: AppServices,
    private val saved: SavedStateHandle,
) : ViewModel(), LinkOps {
    /** Null = not selecting. */
    val selection = MutableStateFlow(saved.get<LongArray>(SELECTED)?.let { SelectionState(it.toSet()) })
    val problem = MutableStateFlow<Failure?>(null)
    val abilities: Set<SourceAbility> = services.folderSources.open(FolderSourceRef.Library).abilities

    val folders: StateFlow<List<String>> = services.folders.observeAll()
        .map { list -> list.map { it.path } }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    override fun startSelecting() = setSelection(SelectionState())
    override fun setSelection(selection: SelectionState) { this.selection.value = selection; saved[SELECTED] = selection.selectedIds.toLongArray() }
    override fun stopSelecting() { selection.value = null; saved[SELECTED] = null }
    override fun problemShown() { problem.value = null }

    override fun createFolder(path: String) = launchSafely { services.folders.ensure(path, FolderOrigin.USER) }
    override fun editTitle(id: Long, title: String) = launchSafely { services.links.setTitle(id, title) }
    override fun move(ids: Set<Long>, path: String) = launchSafely { check(services.links.moveToFolder(ids, path)) }

    override fun addToFolders(ids: Set<Long>, paths: Set<String>) = launchSafely {
        paths.forEach { if (!check(services.links.addTag(ids, it, TagSource.USER))) return@launchSafely }
    }

    override fun perform(action: LinkAction, ids: Set<Long>) = launchSafely {
        val links = services.links
        when (action) {
            LinkAction.OPEN -> open(ids, OpenWith.AUTO)
            LinkAction.OPEN_EXTERNAL -> open(ids, OpenWith.EXTERNAL_BROWSER)
            LinkAction.SHARE -> ids.firstOrNull()?.let { links.get(it) }?.let { check(services.opener.sharePlain(it.url, it.title)) }
            LinkAction.SEND_TO_AI -> services.organizer.sendToAi(ids)
            LinkAction.MOVE_TO_PRODUCTS -> links.setCategory(ids, LinkCategory.PRODUCT)
            LinkAction.MOVE_TO_WEBSITES -> links.setCategory(ids, LinkCategory.WEBSITE)
            LinkAction.REPROCESS -> ids.forEach { check(services.pipeline.reprocess(it)) }
            LinkAction.REFRESH_PRICE -> services.prices.refresh(ids)
            LinkAction.ADD_TO_CART -> links.setInCart(ids, true)
            LinkAction.REMOVE_FROM_CART -> links.setInCart(ids, false)
            LinkAction.MARK_ORDERED -> links.markOrdered(ids)
            LinkAction.REMOVE_FROM_ORDERS -> links.unmarkOrdered(ids)
            LinkAction.DELETE -> links.delete(ids)
            // The screen asks for a folder first (MOVE, ADD_TO_FOLDERS) or edits the title in the sheet.
            else -> Unit
        }
    }

    private suspend fun open(ids: Set<Long>, with: OpenWith) {
        val link = ids.firstOrNull()?.let { services.links.get(it) } ?: return
        check(services.opener.open(link.url, with))
    }

    /** Only the existing opener opens anything; it refuses unsafe addresses (PARITY H04). */
    protected fun <T> check(outcome: Outcome<T>): Boolean {
        if (outcome is Outcome.Failed) problem.value = outcome.reason
        return outcome is Outcome.Ok
    }

    /** Runs [block] off the screen's call; a storage error becomes a message, a cancel stays a cancel. */
    protected fun launchSafely(block: suspend () -> Unit) {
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

    private companion object { const val SELECTED = "selected" }
}
