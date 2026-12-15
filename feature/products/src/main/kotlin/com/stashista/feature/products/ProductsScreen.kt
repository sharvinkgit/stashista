package com.stashista.feature.products

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.ProductsState
import com.stashista.core.model.SelectionState
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.StockFilter
import com.stashista.core.ui.AddLinkDialog
import com.stashista.core.ui.CategoryButton
import com.stashista.core.ui.EmptyState
import com.stashista.core.ui.FolderPicker
import com.stashista.core.ui.LinkAction
import com.stashista.core.ui.LinkActionsSheet
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.ProductCard
import com.stashista.core.ui.RangeKind
import com.stashista.core.ui.SearchField
import com.stashista.core.ui.SelectionTopBar
import com.stashista.core.ui.SortButton
import com.stashista.core.ui.StepRangePanel
import com.stashista.core.ui.failureText
import com.stashista.core.ui.linkActionsFor
import com.stashista.core.ui.rememberStepRangeState
import com.stashista.core.ui.selectAll
import com.stashista.core.ui.selectionActionsFor
import com.stashista.core.ui.toggle
import kotlinx.coroutines.launch

@Composable
fun ProductsScreen(services: AppServices, nav: AppNavigator) {
    val vm: ProductsViewModel = viewModel(factory = viewModelFactory { initializer { ProductsViewModel(services, createSavedStateHandle()) } })
    val view by vm.view.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    ProductsContent(view, selection, vm.abilities, folders, problem, vm, onCart = nav::openCart)
}

private enum class Picker { MOVE, TAGS }

// Dummy stops while there is no price, so the range state exists before the first price does.
private val NoStops = listOf(0.0, 1.0)

/** The screen without its services, so tests and screenshots can feed it any state. [selection] null = not selecting. */
@Composable
internal fun ProductsContent(
    view: ProductsView,
    selection: SelectionState?,
    abilities: Set<SourceAbility>,
    folders: List<String>,
    problem: Failure?,
    actions: ProductsActions,
    onCart: () -> Unit,
    startWithPriceOpen: Boolean = false,
) {
    val state = view.state
    val colors = StashistaTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menuFor by remember { mutableStateOf<LinkItem?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var pricing by rememberSaveable { mutableStateOf(startWithPriceOpen) }
    var picking by remember { mutableStateOf<Pair<Picker, Set<Long>>?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val problemText = problem?.let { failureText(it) }
    LaunchedEffect(problemText) {
        if (problemText != null) {
            snackbar.showSnackbar(problemText)
            actions.problemShown()
        }
    }
    // Result of a price refresh, once it stops running.
    val refreshText = stringResource(R.string.products_refreshed, state.refresh.updated)
    var wasRunning by remember { mutableStateOf(state.refresh.running) }
    LaunchedEffect(state.refresh.running) {
        if (wasRunning && !state.refresh.running) snackbar.showSnackbar(refreshText)
        wasRunning = state.refresh.running
    }
    BackHandler(enabled = selection != null) { actions.stopSelecting() }

    val price = state.price
    val rangeState = rememberStepRangeState(price?.scale?.stops ?: NoStops) { actions.setRange(it) }
    val products = (state.products as? Load.Ready)?.value
    val bulk = selectionActionsFor(abilities).filter { it != LinkAction.SHARE } // multi-share opens with profile sharing (P4)
    val addedText = stringResource(R.string.products_added_cart)
    val viewCart = stringResource(R.string.products_view_cart)
    var more by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (selection != null) {
                SelectionTopBar(
                    selection, products?.size ?: 0,
                    if (selection.selectedIds.isEmpty()) emptyList() else bulk,
                    onAction = { perform(it, selection.selectedIds, actions) { picking = it to selection.selectedIds } },
                    onSelectAll = { actions.setSelection(selection.selectAll(products.orEmpty().map { it.id })) },
                    onClear = actions::stopSelecting,
                )
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(start = Spacing.screenEdge, end = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Text(stringResource(R.string.products_title), style = MaterialTheme.typography.headlineSmall, color = colors.text, modifier = Modifier.weight(1f))
                    CartButton(state.cartCount, onCart)
                    Box {
                        IconButton({ more = true }, Modifier.size(Spacing.touchTarget)) {
                            Icon(StashistaIcons.More, stringResource(R.string.products_more), tint = colors.text)
                        }
                        DropdownMenu(more, { more = false }, shape = StashistaTheme.shapes.menu) {
                            DropdownMenuItem(
                                { Text(stringResource(R.string.products_refresh)) },
                                { more = false; actions.refreshPrices() },
                                enabled = !state.refresh.running,
                            )
                            DropdownMenuItem({ Text(stringResource(R.string.products_open_cart)) }, { more = false; onCart() })
                            DropdownMenuItem(
                                { Text(stringResource(R.string.products_select)) },
                                { more = false; actions.startSelecting() },
                                enabled = !products.isNullOrEmpty(),
                            )
                        }
                    }
                    CategoryButton(state.menu, { actions.select(it.key) })
                }
            }
            if (state.totalProducts > 0) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Spacing.screenEdge),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    SearchField(state.query, actions::setQuery, stringResource(R.string.products_search), Modifier.weight(1f))
                    val filled = price != null && !price.scale.isFull
                    val label = stringResource(R.string.products_price)
                    val onClick = { pricing = !pricing }
                    val modifier = Modifier.defaultMinSize(minHeight = Spacing.touchTarget)
                    if (filled) {
                        FilledTonalButton(onClick, modifier, shape = StashistaTheme.shapes.button) { Icon(StashistaIcons.Filter, null, Modifier.size(18.dp)); Text(label, Modifier.padding(start = Spacing.xs)) }
                    } else {
                        OutlinedButton(onClick, modifier, shape = StashistaTheme.shapes.button) { Icon(StashistaIcons.Filter, null, Modifier.size(18.dp)); Text(label, Modifier.padding(start = Spacing.xs)) }
                    }
                }
            }
            if (state.refresh.running) RefreshBanner(state.refresh.done, state.refresh.total)
            if (pricing && state.totalProducts > 0) {
                if (price != null) {
                    StepRangePanel(
                        rangeState.range, RangeKind.PRICE,
                        onRangeChange = { rangeState.range = it },
                        onReset = rangeState::reset,
                        onDone = { pricing = false },
                        Modifier.padding(horizontal = Spacing.screenEdge),
                        currency = price.currency, currencies = price.currencies,
                        onCurrency = { actions.setCurrency(it); rangeState.reset() },
                    )
                } else {
                    Text(
                        stringResource(R.string.products_no_prices), Modifier.padding(horizontal = Spacing.screenEdge),
                        style = MaterialTheme.typography.bodyMedium, color = colors.text2,
                    )
                }
            }
            if (state.totalProducts > 0 && state.products is Load.Ready) {
                Column(Modifier.padding(horizontal = Spacing.screenEdge)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        val n = products?.size ?: 0
                        Text(
                            if (n == 1) stringResource(R.string.products_count_one) else stringResource(R.string.products_count, n),
                            Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = colors.text,
                        )
                        StockButton(state.stock, actions::setStock)
                        SortButton(state.sort, actions::setSort, options = ProductSorts)
                    }
                    if (view.hiddenOtherCurrency > 0) {
                        Text(
                            stringResource(R.string.products_hidden_currency, view.hiddenOtherCurrency),
                            style = MaterialTheme.typography.bodySmall, color = colors.text2,
                        )
                    }
                }
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val gridState = rememberLazyGridState()
                LaunchedEffect(state.menu.selectedKey, state.sort, state.query, state.stock) { gridState.scrollToItem(0) }
                LoadContent(
                    state.products, actions::retry, stringResource(R.string.products_error),
                    isEmpty = { it.isEmpty() },
                    empty = { Empty(state, price?.scale?.isFull == false, actions, rangeState::reset) { adding = true } },
                    Modifier.fillMaxSize(),
                ) { list ->
                    LazyVerticalGrid(
                        StashistaTheme.grid.products(maxWidth),
                        Modifier.fillMaxSize(), gridState,
                        contentPadding = PaddingValues(Spacing.screenEdge, Spacing.xs, Spacing.screenEdge, Spacing.xxxl),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.productGridGap),
                        verticalArrangement = Arrangement.spacedBy(Spacing.productGridGap),
                    ) {
                        items(list, key = { it.id }) { link ->
                            ProductCard(
                                link,
                                onClick = {
                                    if (selection != null) actions.setSelection(selection.toggle(link.id))
                                    else actions.perform(LinkAction.OPEN, setOf(link.id))
                                },
                                onCartClick = {
                                    if (selection != null) return@ProductCard
                                    if (link.inCart) actions.perform(LinkAction.REMOVE_FROM_CART, setOf(link.id))
                                    else {
                                        actions.perform(LinkAction.ADD_TO_CART, setOf(link.id))
                                        scope.launch {
                                            snackbar.currentSnackbarData?.dismiss()
                                            val result = snackbar.showSnackbar(addedText, viewCart, duration = SnackbarDuration.Short)
                                            if (result == SnackbarResult.ActionPerformed) onCart()
                                        }
                                    }
                                },
                                selected = selection != null && link.id in selection.selectedIds,
                                onLongClick = {
                                    if (selection != null) actions.setSelection(selection.toggle(link.id)) else menuFor = link
                                },
                            )
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    menuFor?.let { link ->
        LinkActionsSheet(
            link, linkActionsFor(link, abilities),
            onAction = { perform(it, setOf(link.id), actions) { picking = it to setOf(link.id) } },
            onEditTitle = { actions.editTitle(link.id, it) },
            onDismiss = { menuFor = null },
        )
    }
    if (adding) {
        AddLinkDialog(
            clipboardHasText = remember { clipboard(context)?.hasPrimaryClip() == true },
            readClipboard = { clipboard(context)?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() },
            onAdd = { url, title -> actions.add(url, title); adding = false },
            onDismiss = { adding = false },
        )
    }
    picking?.let { (kind, ids) ->
        FolderDialog(kind, folders, actions::createFolder, mainFolder = products?.singleOrNull { it.id in ids }?.folderPath, onDismiss = { picking = null }) { paths ->
            if (kind == Picker.MOVE) actions.move(ids, paths.first()) else actions.addToFolders(ids, paths)
            picking = null
            actions.stopSelecting()
        }
    }
}

private fun clipboard(context: Context) = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

private fun perform(action: LinkAction, ids: Set<Long>, actions: ProductsActions, ask: (Picker) -> Unit) {
    when (action) {
        LinkAction.MOVE -> ask(Picker.MOVE)
        LinkAction.ADD_TO_FOLDERS -> ask(Picker.TAGS)
        else -> {
            actions.perform(action, ids)
            if (action == LinkAction.DELETE) actions.stopSelecting()
        }
    }
}

/** Cart with a count badge, 99 at most (PARITY F10). */
@Composable
private fun CartButton(count: Int, onClick: () -> Unit) {
    val colors = StashistaTheme.colors
    val spoken = if (count > 0) stringResource(R.string.products_cart_count, count) else stringResource(R.string.products_cart)
    Box(Modifier.size(Spacing.touchTarget)) {
        IconButton(onClick, Modifier.size(Spacing.touchTarget).semantics { contentDescription = spoken }) {
            Icon(StashistaIcons.Cart, null, tint = colors.text)
        }
        if (count > 0) {
            Text(
                if (count > 99) "99+" else count.toString(),
                Modifier.align(Alignment.TopEnd).padding(top = Spacing.xs, end = Spacing.xs)
                    .clip(RoundedCornerShape(50)).background(colors.primary).padding(horizontal = 5.dp),
                style = MaterialTheme.typography.labelSmall, color = colors.onPrimary,
            )
        }
    }
}

@Composable
private fun StockButton(stock: StockFilter, onStock: (StockFilter) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val name = stockName(stock)
    val spoken = stringResource(R.string.products_stock_label, name)
    Box {
        FilledTonalButton(
            { open = true },
            Modifier.defaultMinSize(minHeight = Spacing.touchTarget)
                .semantics { contentDescription = spoken },
            shape = StashistaTheme.shapes.button,
        ) { Text(name, maxLines = 1) }
        DropdownMenu(open, { open = false }, shape = StashistaTheme.shapes.menu) {
            StockFilter.entries.forEach {
                DropdownMenuItem({ Text(stockName(it)) }, { open = false; onStock(it) })
            }
        }
    }
}

@Composable
private fun stockName(stock: StockFilter) = stringResource(
    when (stock) {
        StockFilter.ALL -> R.string.products_stock_all
        StockFilter.IN_STOCK -> R.string.products_stock_in
        StockFilter.SOLD_OUT -> R.string.products_stock_sold_out
        StockFilter.NO_PRICE -> R.string.products_stock_no_price
    },
)

@Composable
private fun RefreshBanner(done: Int, total: Int) {
    val colors = StashistaTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.screenEdge), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(stringResource(R.string.products_refreshing, done, total), style = MaterialTheme.typography.labelLarge, color = colors.text)
        if (total > 0) LinearProgressIndicator({ (done.toFloat() / total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
        else LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun Empty(state: ProductsState, rangeMoved: Boolean, actions: ProductsActions, resetRange: () -> Unit, onAdd: () -> Unit) {
    when {
        state.totalProducts == 0 -> EmptyState(
            stringResource(R.string.products_empty_title), stringResource(R.string.products_empty_body),
            actionLabel = stringResource(R.string.products_empty_action), onAction = onAdd,
        )
        state.query.isNotBlank() -> EmptyState(
            stringResource(R.string.products_no_results), stringResource(R.string.products_no_results_body, state.query.trim()),
            actionLabel = stringResource(R.string.products_clear_search), onAction = { actions.setQuery("") },
        )
        rangeMoved -> EmptyState(
            stringResource(R.string.products_range_title), stringResource(R.string.products_range_body),
            actionLabel = stringResource(R.string.products_range_action), onAction = resetRange,
        )
        else -> EmptyState(
            stringResource(R.string.products_none_title),
            stringResource(
                when {
                    state.stock == StockFilter.SOLD_OUT -> R.string.products_none_sold_out
                    state.stock == StockFilter.IN_STOCK -> R.string.products_none_in_stock
                    state.stock == StockFilter.NO_PRICE -> R.string.products_none_no_price
                    else -> R.string.products_none_list
                },
            ),
            actionLabel = stringResource(R.string.products_show_all),
            onAction = { actions.setStock(StockFilter.ALL); actions.select(KEY_ALL) },
        )
    }
}

@Composable
private fun FolderDialog(kind: Picker, folders: List<String>, onCreate: (String) -> Unit, mainFolder: String?, onDismiss: () -> Unit, onDone: (Set<String>) -> Unit) {
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    val multi = kind == Picker.TAGS
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (multi) R.string.products_tags_title else R.string.products_move_title)) },
        text = {
            FolderPicker(folders, chosen, { chosen = it }, onCreate = onCreate, multi = multi, mainFolder = mainFolder.takeIf { multi })
        },
        confirmButton = {
            TextButton({ onDone(chosen) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget), enabled = chosen.isNotEmpty()) {
                Text(stringResource(if (multi) R.string.products_tags_confirm else R.string.products_move_confirm))
            }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}
