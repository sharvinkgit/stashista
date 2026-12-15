package com.stashista.feature.products

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkMatcher
import com.stashista.core.model.LinkSort
import com.stashista.core.model.Load
import com.stashista.core.model.OpenWith
import com.stashista.core.model.Outcome
import com.stashista.core.model.ProductsState
import com.stashista.core.model.RangeFilter
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveSource
import com.stashista.core.model.SelectionState
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.StepRange
import com.stashista.core.model.StockFilter
import com.stashista.core.model.TagSource
import com.stashista.core.ui.LinkAction
import com.stashista.core.ui.asLoad
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.StepScale
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val SEARCH_WAIT_MILLIS = 220L // v1.2, PARITY F09

/** [state] plus what the contract has no field for: how many products the price filter hides for their currency. */
internal data class ProductsView(val state: ProductsState = ProductsState(), val hiddenOtherCurrency: Int = 0)

/** Everything the Products screen can ask for. The ViewModel does it; screenshot tests pass a silent copy. */
internal interface ProductsActions {
    fun setQuery(text: String)
    fun setSort(sort: LinkSort)
    fun setStock(stock: StockFilter)
    fun select(key: String)
    fun setRange(range: StepRange)
    fun setCurrency(currency: String)
    fun retry()
    fun refreshPrices()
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

/** The handles as values, not positions, so they survive a restart and a change of stops. */
internal data class KeptRange(val low: Double, val high: Double, val highAtEnd: Boolean) {
    fun on(stops: List<Double>): StepRange {
        val last = stops.lastIndex
        var l = StepScale.nearestIndex(stops, low)
        var h = if (highAtEnd) last else StepScale.nearestIndex(stops, high)
        if (l >= h) { if (h == last) l = h - 1 else h = l + 1 }
        return StepRange(stops, l, h)
    }

    companion object {
        fun of(r: StepRange) = KeptRange(r.stops[r.low], r.stops[r.high], r.high == r.stops.lastIndex)
    }
}

private data class Pick(
    val key: String = KEY_ALL,
    val stock: StockFilter = StockFilter.ALL,
    val sort: LinkSort = LinkSort.NEWEST,
    val range: KeptRange? = null, // null = full range
    val currency: String? = null, // null = the most common
)

/** Products state over [AppServices] only. Order: search, list, stock, sort, then the price slider. */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
internal class ProductsViewModel(
    private val services: AppServices,
    private val saved: SavedStateHandle = SavedStateHandle(),
) : ViewModel(), ProductsActions {
    private val typed = MutableStateFlow(saved.get<String>(Q) ?: "")
    private val pick = MutableStateFlow(restore())
    private val reload = MutableStateFlow(0)

    /** Null = not selecting. */
    val selection = MutableStateFlow<SelectionState?>(null)
    val problem = MutableStateFlow<Failure?>(null)
    val abilities: Set<SourceAbility> = services.folderSources.open(FolderSourceRef.Library).abilities

    val folders: StateFlow<List<String>> = services.folders.observeAll()
        .map { list -> list.map { it.path } }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val shown = combine(
        reload.flatMapLatest { services.links.observeProducts().asLoad() },
        typed.debounce { if (it.isBlank()) 0L else SEARCH_WAIT_MILLIS },
        pick,
    ) { load, query, p ->
        if (load !is Load.Ready) return@combine ProductsView(ProductsState(products = load, sort = p.sort, stock = p.stock))
        val all = load.value
        val menu = productsMenu(all, p.key)
        val inList = folderFilter(menu.selectedKey)
        val matches = LinkMatcher.of(query, LinkMatcher.Scope.PRODUCTS)
        val wanted = sortProducts(all.filter { inList(it) && matches(it) && p.stock.matches(it) }, p.sort)

        // The slider covers every product, so its ends do not move while you search.
        val currencies = StepRange.currencies(all.map { measureOf(it)?.currency })
        val currency = p.currency?.takeIf { it in currencies } ?: currencies.firstOrNull()
        val top = all.mapNotNull { measureOf(it)?.takeIf { m -> m.currency == currency }?.max }.maxOrNull()
        val full = top?.let { StepRange.of(it) }
        val range = full?.let { p.range?.on(it.stops) ?: it }
        val result = StepRange.filter(wanted, range, currency, ::measureOf)
        ProductsView(
            ProductsState(
                products = Load.Ready(result.items), totalProducts = all.size, sort = p.sort, stock = p.stock, menu = menu,
                price = range?.let { RangeFilter(it, currency, currencies) },
            ),
            result.hiddenOtherCurrency,
        )
    }.flowOn(Dispatchers.Default)

    val view: StateFlow<ProductsView> = combine(
        shown, typed, services.links.observeCart().map { it.size }.catch { emit(0) }, services.prices.state,
    ) { v, query, cart, refresh -> v.copy(state = v.state.copy(query = query, cartCount = cart, refresh = refresh)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProductsView())

    override fun setQuery(text: String) { typed.value = text; saved[Q] = text }
    override fun setSort(sort: LinkSort) = change { it.copy(sort = sort) }
    override fun setStock(stock: StockFilter) = change { it.copy(stock = stock) }
    override fun select(key: String) = change { it.copy(key = key) }
    override fun setRange(range: StepRange) = change { it.copy(range = KeptRange.of(range)) }
    // A new currency has its own stops, so the range starts again at full (DESIGN.md section 6).
    override fun setCurrency(currency: String) = change { it.copy(currency = currency, range = null) }
    override fun retry() { reload.value++ }
    override fun refreshPrices() { services.prices.refresh(null) }
    override fun problemShown() { problem.value = null }
    override fun startSelecting() { selection.value = SelectionState() }
    override fun setSelection(selection: SelectionState) { this.selection.value = selection }
    override fun stopSelecting() { selection.value = null }

    private fun change(f: (Pick) -> Pick) {
        pick.update(f)
        pick.value.let { p ->
            saved[KEY] = p.key; saved[STOCK] = p.stock.name; saved[SORT] = p.sort.name; saved[CURRENCY] = p.currency
            saved[LOW] = p.range?.low; saved[HIGH] = p.range?.high; saved[AT_END] = p.range?.highAtEnd
        }
    }

    private fun restore() = Pick(
        key = saved.get<String>(KEY) ?: KEY_ALL,
        stock = StockFilter.entries.firstOrNull { it.name == saved.get<String>(STOCK) } ?: StockFilter.ALL,
        sort = LinkSort.entries.firstOrNull { it.name == saved.get<String>(SORT) } ?: LinkSort.NEWEST,
        range = saved.get<Double>(LOW)?.let { lo ->
            saved.get<Double>(HIGH)?.let { hi -> KeptRange(lo, hi, saved.get<Boolean>(AT_END) == true) }
        },
        currency = saved.get<String>(CURRENCY),
    )

    /** A folder made in the picker is saved now, so it exists when the move or tag is applied. */
    override fun createFolder(path: String) = launchSafely { services.folders.ensure(path, FolderOrigin.USER) }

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

private const val Q = "q"
private const val KEY = "key"
private const val STOCK = "stock"
private const val SORT = "sort"
private const val CURRENCY = "currency"
private const val LOW = "low"
private const val HIGH = "high"
private const val AT_END = "atEnd"
