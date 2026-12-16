package com.stashista.feature.cart

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.SelectionState
import com.stashista.core.model.SourceAbility
import com.stashista.core.ui.EmptyState
import com.stashista.core.ui.LinkAction
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.failureText
import com.stashista.core.ui.toggle
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun OrdersScreen(services: AppServices, nav: AppNavigator) {
    val vm: OrdersViewModel = viewModel(factory = viewModelFactory { initializer { OrdersViewModel(services, createSavedStateHandle()) } })
    val orders by vm.orders.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    OrdersContent(orders, selection, vm.abilities, folders, problem, vm, onBack = nav::back, onCart = nav::openCart)
}

/** The screen without its services. [selection] null = not selecting. */
@Composable
internal fun OrdersContent(
    orders: Load<List<LinkItem>>,
    selection: SelectionState?,
    abilities: Set<SourceAbility>,
    folders: List<String>,
    problem: Failure?,
    actions: OrdersActions,
    onBack: () -> Unit,
    onCart: () -> Unit,
) {
    val colors = StashistaTheme.colors
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var menuFor by remember { mutableStateOf<LinkItem?>(null) }
    var picking by remember { mutableStateOf<Pair<Picker, Set<Long>>?>(null) }
    var deleting by remember { mutableStateOf<LinkItem?>(null) }
    val problemText = problem?.let { failureText(it) }
    LaunchedEffect(problemText) {
        if (problemText != null) {
            snackbar.showSnackbar(problemText)
            actions.problemShown()
        }
    }
    BackHandler(enabled = selection != null) { actions.stopSelecting() }
    val list = (orders as? Load.Ready)?.value
    val removed = stringResource(R.string.orders_removed)
    val deleted = stringResource(R.string.orders_deleted)
    fun say(text: String) { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(text) } }

    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (selection != null && list != null) {
                SelectionBar(selection, list, listOf(LinkAction.REMOVE_FROM_ORDERS), abilities, actions) { picking = it }
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    BackButton(onBack)
                    Text(stringResource(R.string.orders_title), style = MaterialTheme.typography.headlineSmall, color = colors.text, modifier = Modifier.weight(1f))
                    if (!list.isNullOrEmpty()) {
                        TextButton(actions::startSelecting, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.cart_select)) }
                    }
                }
            }
            LoadContent(
                orders, actions::retry, stringResource(R.string.orders_error),
                isEmpty = { it.isEmpty() },
                empty = {
                    EmptyState(
                        stringResource(R.string.orders_empty_title), stringResource(R.string.orders_empty_body),
                        actionLabel = stringResource(R.string.orders_empty_action), onAction = onCart,
                    )
                },
                Modifier.weight(1f),
            ) { rows ->
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(Spacing.screenEdge, Spacing.xs, Spacing.screenEdge, Spacing.xxxl),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    item(key = "count") {
                        Text(
                            pluralStringResource(R.plurals.orders_count, rows.size, rows.size),
                            style = MaterialTheme.typography.titleSmall, color = colors.text,
                        )
                    }
                    items(rows, key = { it.id }) { link ->
                        OrderRow(
                            link,
                            selected = selection != null && link.id in selection.selectedIds,
                            selecting = selection != null,
                            onClick = { selection.tap(link.id, actions) { actions.perform(LinkAction.OPEN, setOf(link.id)) } },
                            onLongClick = { if (selection != null) actions.setSelection(selection.toggle(link.id)) else menuFor = link },
                            onOpen = { actions.perform(LinkAction.OPEN, setOf(link.id)) },
                            onRemove = { actions.perform(LinkAction.REMOVE_FROM_ORDERS, setOf(link.id)); say(removed) },
                            onDelete = { deleting = link },
                        )
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    LinkMenus(menuFor, picking, abilities, folders, list.orEmpty(), actions, { menuFor = null }, { picking = it })
    deleting?.let { link ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.orders_delete_title)) },
            text = { Text(stringResource(R.string.orders_delete_body, link.title)) },
            confirmButton = {
                TextButton({ deleting = null; actions.perform(LinkAction.DELETE, setOf(link.id)); say(deleted) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                    Text(stringResource(R.string.orders_delete), color = colors.error)
                }
            },
            dismissButton = {
                TextButton({ deleting = null }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun OrderRow(
    link: LinkItem,
    selected: Boolean,
    selecting: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = StashistaTheme.colors
    var menu by remember { mutableStateOf(false) }
    val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(link.orderedAt ?: link.updatedAt))
    LinkRowShell(
        link, 64.dp, selected, onClick, onLongClick,
        trailing = {
            if (!selecting) Box {
                IconButton({ menu = true }, Modifier.size(Spacing.touchTarget)) {
                    Icon(StashistaIcons.More, stringResource(R.string.orders_more), tint = colors.text)
                }
                DropdownMenu(menu, { menu = false }, shape = StashistaTheme.shapes.menu) {
                    DropdownMenuItem({ Text(stringResource(R.string.orders_open)) }, { menu = false; onOpen() })
                    DropdownMenuItem({ Text(stringResource(R.string.orders_remove)) }, { menu = false; onRemove() })
                    DropdownMenuItem({ Text(stringResource(R.string.orders_delete), color = colors.error) }, { menu = false; onDelete() })
                }
            } else Box(Modifier.size(Spacing.s))
        },
    ) {
        if (!link.price.isNullOrBlank()) PriceLine(link)
        Text(stringResource(R.string.orders_ordered, date), style = MaterialTheme.typography.labelLarge, color = colors.text2)
    }
}
