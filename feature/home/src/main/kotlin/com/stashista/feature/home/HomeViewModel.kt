package com.stashista.feature.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.HomeState
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkMatcher
import com.stashista.core.model.LinkSort
import com.stashista.core.model.Load
import com.stashista.core.model.OpenWith
import com.stashista.core.model.Outcome
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveSource
import com.stashista.core.model.SelectionState
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.TagSource
import com.stashista.core.ui.LinkAction
import com.stashista.core.ui.asLoad
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val SEARCH_WAIT_MILLIS = 250L

/** Everything the Home screen can ask for. The ViewModel does it; screenshot tests pass a silent copy. */
internal interface HomeActions {
    fun setQuery(text: String)
    fun setSort(sort: LinkSort)
    fun select(key: String)
    fun retry()
    fun sync()
    fun noticeShown()
    fun add(url: String, title: String?)
    fun startSelecting()
    fun setSelection(selection: SelectionState)
    fun stopSelecting()
    fun perform(action: LinkAction, ids: Set<Long>)
    fun editTitle(id: Long, title: String)
    fun move(ids: Set<Long>, path: String)
    fun addToFolders(ids: Set<Long>, paths: Set<String>)
    fun problemShown()
    fun createFolder(path: String)
}

/** Home state over [AppServices] only: no repository is touched from a composable. */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
/** Search, sort and list survive process death in [saved]; filtering runs on [work] (PLAN 4.9). */
internal class HomeViewModel(
    private val services: AppServices,
    private val saved: SavedStateHandle = SavedStateHandle(),
    work: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel(), HomeActions {
    private val typed = MutableStateFlow(saved.get<String>(SAVED_QUERY) ?: "")
    private val sort = MutableStateFlow(LinkSort.entries.firstOrNull { it.name == saved.get<String>(SAVED_SORT) } ?: LinkSort.NEWEST)
    private val key = MutableStateFlow(saved.get<String>(SAVED_KEY) ?: KEY_ALL)
    private val reload = MutableStateFlow(0)
    private val dismissed = MutableStateFlow<Long?>(null)

    /** Null = not selecting. */
    val selection = MutableStateFlow<SelectionState?>(null)
    val problem = MutableStateFlow<Failure?>(null)
    val abilities: Set<SourceAbility> = services.folderSources.open(FolderSourceRef.Library).abilities

    val folders: StateFlow<List<String>> = services.folders.observeAll()
        .map { list -> list.map { it.path } }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val shown = combine(
        reload.flatMapLatest { services.links.observeAll().asLoad() },
        typed.debounce { if (it.isBlank()) 0L else SEARCH_WAIT_MILLIS },
        sort,
        key,
    ) { load, query, order, selected ->
        when (load) {
            is Load.Ready -> {
                val all = load.value
                val menu = homeMenu(all, selected)
                val inList = categoryFilter(menu.selectedKey)
                val matches = LinkMatcher.of(query, LinkMatcher.Scope.HOME)
                HomeState(
                    links = Load.Ready(sortLinks(all.filter { inList(it) && matches(it) }, order)),
                    totalLinks = all.size, sort = order, menu = menu,
                )
            }
            else -> HomeState(links = load, sort = order)
        }
    }.flowOn(work)

    val state: StateFlow<HomeState> = combine(
        shown, typed, services.pipeline.state,
        services.pending.observeCount().catch { emit(0) }, dismissed,
    ) { home, query, run, waiting, gone ->
        home.copy(
            query = query, waiting = waiting,
            processing = if (run.notice?.id == gone) run.copy(notice = null) else run,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    override fun setQuery(text: String) { typed.value = text; saved[SAVED_QUERY] = text }
    override fun setSort(sort: LinkSort) { this.sort.value = sort; saved[SAVED_SORT] = sort.name }
    override fun select(key: String) { this.key.value = key; saved[SAVED_KEY] = key }

    /** A folder made in the picker is saved now, so it exists when the move or tag is applied. */
    override fun createFolder(path: String) = launchSafely { services.folders.ensure(path, FolderOrigin.USER) }
    override fun retry() { reload.value++ }
    override fun sync() { services.pipeline.processNow() }
    override fun noticeShown() { dismissed.value = state.value.processing.notice?.id }
    override fun problemShown() { problem.value = null }
    override fun startSelecting() { selection.value = SelectionState() }
    override fun setSelection(selection: SelectionState) { this.selection.value = selection }
    override fun stopSelecting() { selection.value = null }

    override fun add(url: String, title: String?) = launchSafely {
        services.pipeline.submit(SaveRequest(url, SaveSource.ADD_DIALOG, title))
    }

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

    private fun <T> check(outcome: Outcome<T>): Boolean {
        if (outcome is Outcome.Failed) problem.value = outcome.reason
        return outcome is Outcome.Ok
    }

    /** Runs [block] off the screen's call; a storage error becomes a message, a cancel stays a cancel. */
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

private const val SAVED_QUERY = "q"
private const val SAVED_SORT = "sort"
private const val SAVED_KEY = "key"
