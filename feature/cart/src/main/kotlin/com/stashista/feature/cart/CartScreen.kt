package com.stashista.feature.cart

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.CartState
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkItem
import com.stashista.core.model.MainTab
import com.stashista.core.model.SelectionState
import com.stashista.core.model.SourceAbility
import com.stashista.core.ui.EmptyState
import com.stashista.core.ui.LinkAction
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.failureText
import com.stashista.core.ui.toggle
import kotlinx.coroutines.launch

@Composable
fun CartScreen(services: AppServices, nav: AppNavigator) {
    val vm: CartViewModel = viewModel(factory = viewModelFactory { initializer { CartViewModel(services, createSavedStateHandle()) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    CartContent(
        state, selection, vm.abilities, folders, problem, vm,
        onBack = nav::back, onOrders = nav::openOrders, onProducts = { nav.openTab(MainTab.PRODUCTS) },
    )
}

/** The screen without its services, so tests and screenshots can feed it any state. [selection] null = not selecting. */
@Composable
internal fun CartContent(
    state: CartState,
    selection: SelectionState?,
    abilities: Set<SourceAbility>,
    folders: List<String>,
    problem: Failure?,
    actions: CartActions,
    onBack: () -> Unit,
    onOrders: () -> Unit,
    onProducts: () -> Unit,
    startWithCheckout: Boolean = false,
) {
    val colors = StashistaTheme.colors
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var menuFor by remember { mutableStateOf<LinkItem?>(null) }
    var picking by remember { mutableStateOf<Pair<Picker, Set<Long>>?>(null) }
    var checkout by rememberSaveable { mutableStateOf(startWithCheckout) }
    val problemText = problem?.let { failureText(it) }
    LaunchedEffect(problemText) {
        if (problemText != null) {
            snackbar.showSnackbar(problemText)
            actions.problemShown()
        }
    }
    BackHandler(enabled = selection != null) { actions.stopSelecting() }

    val items = state.list()
    val movedOne = pluralStringResource(R.plurals.cart_moved, 1, 1)
    val view = stringResource(R.string.cart_view)
    val moved = pluralStringResource(R.plurals.cart_moved, items?.size ?: 0, items?.size ?: 0)
    // Says how many moved, with a way to see them (PARITY H03). The text is made before the list changes.
    fun showMoved(text: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(text, view) == SnackbarResult.ActionPerformed) onOrders()
        }
    }

    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (selection != null && items != null) {
                SelectionBar(selection, items, listOf(LinkAction.REMOVE_FROM_CART, LinkAction.MARK_ORDERED), abilities, actions) { picking = it }
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(start = Spacing.xs, end = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    BackButton(onBack)
                    Text(stringResource(R.string.cart_title), style = MaterialTheme.typography.headlineSmall, color = colors.text, modifier = Modifier.weight(1f))
                    if (!items.isNullOrEmpty()) {
                        TextButton(actions::startSelecting, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.cart_select)) }
                    }
                    TextButton(onOrders, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                        Icon(StashistaIcons.Check, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.cart_orders), Modifier.padding(start = Spacing.xs))
                    }
                }
            }
            LoadContent(
                state.items, actions::retry, stringResource(R.string.cart_error),
                isEmpty = { it.isEmpty() },
                empty = {
                    EmptyState(
                        stringResource(R.string.cart_empty_title), stringResource(R.string.cart_empty_body),
                        actionLabel = stringResource(R.string.cart_empty_action), onAction = onProducts,
                    )
                },
                Modifier.weight(1f),
            ) { list ->
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(Spacing.screenEdge, Spacing.xs, Spacing.screenEdge, Spacing.l),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    items(list, key = { it.id }) { link ->
                        CartRow(
                            link,
                            selected = selection != null && link.id in selection.selectedIds,
                            onClick = { selection.tap(link.id, actions) { actions.perform(LinkAction.OPEN, setOf(link.id)) } },
                            onLongClick = { if (selection != null) actions.setSelection(selection.toggle(link.id)) else menuFor = link },
                            onRemove = { actions.perform(LinkAction.REMOVE_FROM_CART, setOf(link.id)) },
                            onOrdered = { actions.markOrdered(setOf(link.id)); showMoved(movedOne) },
                            selecting = selection != null,
                        )
                    }
                }
            }
            if (!items.isNullOrEmpty()) CheckoutBar(items.size, state) { checkout = true }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    LinkMenus(menuFor, picking, abilities, folders, items.orEmpty(), actions, { menuFor = null }, { picking = it })
    if (checkout && !items.isNullOrEmpty()) {
        CheckoutDialog(
            items, onOpenShop = actions::openShop, onDismiss = { checkout = false },
            onConfirm = { checkout = false; actions.markOrdered(items.map { it.id }.toSet()); showMoved(moved) },
        )
    }
}

@Composable
private fun CartRow(
    link: LinkItem,
    selected: Boolean,
    selecting: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRemove: () -> Unit,
    onOrdered: () -> Unit,
) {
    LinkRowShell(
        link, 72.dp, selected, onClick, onLongClick,
        trailing = {
            if (!selecting) IconButton(onRemove, Modifier.size(Spacing.touchTarget)) {
                Icon(StashistaIcons.Close, stringResource(R.string.cart_remove), tint = StashistaTheme.colors.text)
            } else Box(Modifier.size(Spacing.s))
        },
    ) {
        PriceLine(link)
        if (!selecting) TextButton(onOrdered, Modifier.defaultMinSize(minHeight = Spacing.touchTarget), contentPadding = PaddingValues(0.dp)) {
            Icon(StashistaIcons.Check, null, Modifier.size(16.dp))
            Text(stringResource(R.string.cart_mark_ordered), Modifier.padding(start = Spacing.xs))
        }
    }
}

/** Count, total (or why there is none) and Checkout (PARITY H02). */
@Composable
private fun CheckoutBar(count: Int, state: CartState, onCheckout: () -> Unit) {
    val colors = StashistaTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.screenEdge, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Column(Modifier.weight(1f)) {
            Text(pluralStringResource(R.plurals.cart_items, count, count), style = MaterialTheme.typography.labelMedium, color = colors.text2)
            if (state.total != null) {
                Text(state.total!!, style = MaterialTheme.typography.titleLarge, color = colors.primary)
                if (state.pricedCount < count) {
                    Text(
                        stringResource(R.string.cart_estimated, state.pricedCount, count),
                        style = MaterialTheme.typography.labelSmall, color = colors.text2,
                    )
                }
            } else {
                Text(
                    stringResource(if (state.mixedCurrencies) R.string.cart_mixed else R.string.cart_total_unavailable),
                    style = MaterialTheme.typography.bodyMedium, color = colors.text,
                )
            }
        }
        Button(onCheckout, Modifier.defaultMinSize(minHeight = Spacing.touchTarget), shape = StashistaTheme.shapes.button) {
            Text(stringResource(R.string.cart_checkout))
        }
    }
}

/**
 * Asks before moving everything to Orders (PARITY H03). Above the question, one button per shop opens its product
 * page through the safe opener, so the purchase happens on the shop's own site first (PARITY H04). A shop with
 * several items opens the next one each time.
 */
@Composable
private fun CheckoutDialog(items: List<LinkItem>, onOpenShop: (String) -> Unit, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val shops = remember(items) { shopsOf(items) }
    var opened by rememberSaveable { mutableStateOf(mapOf<String, Int>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cart_checkout)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Text(pluralStringResource(R.plurals.cart_checkout_body, items.size, items.size), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.cart_handoff), style = MaterialTheme.typography.bodyMedium, color = StashistaTheme.colors.text2)
                shops.forEach { shop ->
                    val next = (opened[shop.name] ?: 0) % shop.urls.size
                    OutlinedButton(
                        { onOpenShop(shop.urls[next]); opened = opened + (shop.name to next + 1) },
                        Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.touchTarget),
                        shape = StashistaTheme.shapes.button,
                    ) {
                        Text(
                            if (shop.urls.size == 1) stringResource(R.string.cart_open_shop, shop.name)
                            else stringResource(R.string.cart_open_shop_n, shop.name, next + 1, shop.urls.size),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onConfirm, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.cart_move_to_orders)) }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}
