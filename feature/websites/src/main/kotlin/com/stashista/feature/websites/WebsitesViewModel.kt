package com.stashista.feature.websites

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkSort
import com.stashista.core.model.Load
import com.stashista.core.model.OpenWith
import com.stashista.core.model.Outcome
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.SaveSource
import com.stashista.core.model.SelectionState
import com.stashista.core.model.StepRange
import com.stashista.core.model.TagSource
import com.stashista.core.model.WebsitesState
import com.stashista.core.ui.LinkAction
import com.stashista.core.ui.asLoad
import com.stashista.core.ui.selectAll
import com.stashista.core.ui.toggle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One message after an action; the screen shows it once and calls [WebsitesViewModel.noticeShown]. */
/** The state plus what the state has no room for: how many links the slider hides. */
internal data class WebsitesView(val state: WebsitesState = WebsitesState(), val hiddenOtherCurrency: Int = 0)

internal sealed interface Notice {
    data class Problem(val reason: Failure) : Notice
    data class AlreadySaved(val title: String) : Notice
    data object Saved : Notice
}

private const val QUERY = "query"
private const val SORT = "sort"
private const val MENU = "menu"
private const val LOW = "low"
private const val HIGH = "high"
private const val CURRENCY = "currency"
private const val SELECTING = "selecting"
private const val SELECTED = "selected"
private const val SEARCH_DELAY_MILLIS = 220L
private const val SHOP_DELAY_MILLIS = 700L
private const val MAX_QUERY = 500

/**
 * State of the Websites tab (PLAN 4.9). Search text, sort, chosen list, slider values and the selection live in
 * [handle], so they survive process death. Filtering runs on [computeOn].
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
internal class WebsitesViewModel(
    private val services: AppServices,
    private val handle: SavedStateHandle,
    computeOn: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    /** What the search box shows right now; the list follows 220 ms later (F15). */
    val typed: StateFlow<String> = handle.getStateFlow(QUERY, "")

    private val attempt = MutableStateFlow(0)
    fun retry() { attempt.value++ }

    private val appliedQuery = typed.debounce { if (it.isBlank()) 0L else SEARCH_DELAY_MILLIS }.map { it.trim() }
    private val sort = handle.getStateFlow(SORT, LinkSort.NEWEST.name)
    private val menu = handle.getStateFlow(MENU, KEY_ALL)
    private val low = handle.getStateFlow<Double?>(LOW, null)
    private val high = handle.getStateFlow<Double?>(HIGH, null)
    private val currency = handle.getStateFlow<String?>(CURRENCY, null)

    val view: StateFlow<WebsitesView> = combine(
        attempt.flatMapLatest { services.links.observeNonProducts().asLoad() },
        services.sitePrices.observeAll(),
        combine(appliedQuery, sort, menu) { q, s, m -> Triple(q, s, m) },
        combine(low, high, currency) { l, h, c -> Triple(l, h, c) },
    ) { links, ranges, (q, s, m), (l, h, c) ->
        val filters = Filters(q, LinkSort.entries.firstOrNull { it.name == s }?.takeIf { it in WebsiteSorts } ?: LinkSort.NEWEST, m, l, h, c)
        when (links) {
            Load.Loading -> WebsitesView(WebsitesState(query = q, sort = filters.sort))
            is Load.Failed -> WebsitesView(WebsitesState(sites = links, query = q, sort = filters.sort))
            is Load.Ready -> siteView(links.value, ranges, filters).let {
                WebsitesView(WebsitesState(Load.Ready(it.sites), q, filters.sort, it.menu, ranges, it.price), it.hiddenOtherCurrency)
            }
        }
    }.flowOn(computeOn).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WebsitesView())
    val state: StateFlow<WebsitesState> = view.map { it.state }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WebsitesState())

    val selecting: StateFlow<Boolean> = handle.getStateFlow(SELECTING, false)
    val selection: StateFlow<SelectionState> =
        handle.getStateFlow(SELECTED, LongArray(0)).map { SelectionState(it.toSet()) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, SelectionState())

    val folders: StateFlow<List<String>> = services.folders.observeAll().map { list -> list.map { it.path } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val noticeFlow = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = noticeFlow

    // Searching, sorting and choosing a list.
    fun setQuery(text: String) { handle[QUERY] = text.take(MAX_QUERY) }
    fun setSort(value: LinkSort) { handle[SORT] = value.name }
    fun setCategory(key: String) { handle[MENU] = key }
    fun setCurrency(value: String) { handle[CURRENCY] = value }

    /** F17: the slider moved. Full range clears it. */
    fun setRange(range: StepRange) {
        handle[LOW] = if (range.isFull) null else range.stops[range.low]
        handle[HIGH] = if (range.high == range.stops.lastIndex) null else range.stops[range.high]
    }

    fun showAll() { setQuery(""); setCategory(KEY_ALL); clearRange() }
    fun clearRange() { handle[LOW] = null; handle[HIGH] = null }

    /** F18: while this screen is shown, the shops on it get their range 700 ms after the list settles. Never with AI. */
    suspend fun watchShops() {
        state.map { (it.sites as? Load.Ready)?.value.orEmpty().let(::shopDomains) }
            .distinctUntilChanged()
            .debounce(SHOP_DELAY_MILLIS)
            .collect { if (it.isNotEmpty()) services.prices.refreshShopRangesSoon(it) }
    }

    // Selection (PARITY E, multi-select).
    fun startSelecting() { handle[SELECTING] = true }
    fun toggle(id: Long) = select(ticked().toggle(id))
    fun selectAll(ids: Collection<Long>) = select(ticked().selectAll(ids))
    // Read from the handle, not from [selection], which lags a moment: two quick taps must both count.
    private fun ticked() = SelectionState((handle.get<LongArray>(SELECTED) ?: LongArray(0)).toSet())
    fun clearSelection() { handle[SELECTING] = false; handle[SELECTED] = LongArray(0) }
    private fun select(next: SelectionState) { handle[SELECTED] = next.selectedIds.toLongArray() }

    /** The ticked links that are still in the list. */
    fun selectedIds(): Set<Long> {
        val shown = (state.value.sites as? Load.Ready)?.value.orEmpty().mapTo(HashSet()) { it.id }
        return ticked().selectedIds.filterTo(HashSet()) { it in shown }
    }

    fun noticeShown() { noticeFlow.value = null }

    // Actions. Move and Add to folders need the picker, so the screen calls [moveTo] and [addToFolders] after it.
    fun act(action: LinkAction, link: LinkItem) {
        viewModelScope.launch {
            when (action) {
                LinkAction.OPEN -> open(link.url, OpenWith.AUTO)
                LinkAction.OPEN_EXTERNAL -> open(link.url, OpenWith.EXTERNAL_BROWSER)
                LinkAction.SHARE -> (services.opener.sharePlain(link.url, link.title) as? Outcome.Failed)?.let { problem(it.reason) }
                LinkAction.SEND_TO_AI -> services.organizer.sendToAi(listOf(link.id))
                LinkAction.MOVE_TO_PRODUCTS -> services.links.setCategory(listOf(link.id), LinkCategory.PRODUCT)
                LinkAction.MOVE_TO_WEBSITES -> services.links.setCategory(listOf(link.id), LinkCategory.WEBSITE)
                LinkAction.REPROCESS -> (services.pipeline.reprocess(link.id) as? Outcome.Failed)?.let { problem(it.reason) }
                LinkAction.DELETE -> services.links.delete(listOf(link.id))
                // Not offered for a website: the sheet only lists what [linkActionsFor] allows.
                else -> Unit
            }
        }
    }

    fun editTitle(link: LinkItem, title: String) {
        viewModelScope.launch { services.links.setTitle(link.id, title) }
    }

    fun moveTo(ids: Set<Long>, path: String) {
        viewModelScope.launch { (services.links.moveToFolder(ids, path) as? Outcome.Failed)?.let { problem(it.reason) } }
    }

    fun addToFolders(ids: Set<Long>, paths: Set<String>) {
        viewModelScope.launch {
            for (path in paths) (services.links.addTag(ids, path, TagSource.USER) as? Outcome.Failed)?.let { problem(it.reason) }
        }
    }

    /** A folder made in the picker is kept even when it is empty. */
    fun createFolder(path: String) {
        viewModelScope.launch { services.folders.ensure(path, FolderOrigin.USER) }
    }

    fun deleteSelected() {
        val ids = selectedIds()
        clearSelection()
        viewModelScope.launch { services.links.delete(ids) }
    }

    fun add(url: String, title: String?) {
        viewModelScope.launch {
            noticeFlow.value = when (val r = services.pipeline.submit(SaveRequest(url, SaveSource.ADD_DIALOG, title))) {
                SaveResult.Queued -> Notice.Saved
                is SaveResult.AlreadySaved -> Notice.AlreadySaved(r.title)
                SaveResult.AlreadyWaiting -> Notice.Saved
                SaveResult.NotALink -> Notice.Problem(Failure.INVALID_LINK)
                is SaveResult.Failed -> Notice.Problem(r.reason)
            }
        }
    }

    private fun open(url: String, with: OpenWith) {
        (services.opener.open(url, with) as? Outcome.Failed)?.let { problem(it.reason) }
    }

    private fun problem(reason: Failure) { noticeFlow.value = Notice.Problem(reason) }
}
