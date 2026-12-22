package com.stashista.feature.cart

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.failureText
import com.stashista.core.ui.menu.ItemMenuHost
import com.stashista.core.ui.menu.ItemMenuState
import com.stashista.core.ui.menu.ItemSelectionBar
import com.stashista.core.ui.menu.rememberItemMenuState
import com.stashista.core.ui.shell.HeadingRow
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.StateMessage
import com.stashista.core.ui.shell.TitleBar
import com.stashista.core.ui.shell.ToastHost
import com.stashista.core.ui.shell.ToastMessage
import java.text.DateFormat
import java.util.Date

@Composable
fun OrdersScreen(services: AppServices, nav: AppNavigator) {
    val vm: OrdersViewModel = viewModel(factory = viewModelFactory { initializer { OrdersViewModel(services) } })
    val orders = vm.orders.collectAsStateWithLifecycle().value
    val problem = vm.problem.collectAsStateWithLifecycle().value
    OrdersContent(orders, problem, vm, onBack = nav::back, onCart = nav::openCart, onEdit = nav::editItem, onCreateCollection = { nav.editProfile() })
}

/** The screen without its view model. */
@Composable
internal fun OrdersContent(
    orders: Load<List<LinkItem>>,
    problem: Failure?,
    actions: OrdersActions,
    onBack: () -> Unit,
    onCart: () -> Unit,
    onEdit: (Long) -> Unit = {},
    onCreateCollection: () -> Unit = {},
    menu: ItemMenuState = rememberItemMenuState(),
) {
    val colors = StashistaTheme.colors
    var toast by remember { mutableStateOf<ToastMessage?>(null) }
    val problemText = problem?.let { failureText(it) }
    LaunchedEffect(problemText) {
        if (problemText != null) {
            toast = ToastMessage(problemText)
            actions.problemShown()
        }
    }
    BackHandler(menu.selecting) { menu.clearSelection() }
    val list = (orders as? Load.Ready)?.value
    Box(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (menu.selecting && list != null) {
                ItemSelectionBar(menu, list, ordered = true)
            } else {
                TitleBar(stringResource(R.string.orders_title), onBack) {
                    if (!list.isNullOrEmpty()) {
                        OutlineButton(stringResource(R.string.cart_select), menu::startSelecting, small = true)
                    }
                }
            }
            LoadContent(
                orders, actions::retry, stringResource(R.string.orders_error),
                isEmpty = { it.isEmpty() },
                empty = {
                    StateMessage(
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
                        HeadingRow(pluralStringResource(R.plurals.orders_count, rows.size, rows.size), Modifier.padding(bottom = Spacing.xs))
                    }
                    items(rows, key = { it.id }) { link ->
                        OrderRow(
                            link,
                            selected = link.id in menu.selection.selectedIds,
                            selecting = menu.selecting,
                            onClick = { if (menu.selecting) menu.select(link.id) else actions.open(link.url) },
                            onLongClick = { if (menu.selecting) menu.select(link.id) else menu.open(link) },
                            onMore = { menu.open(link) },
                        )
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.s)) {
            ToastHost(toast, onDone = { toast = null })
            ToastHost(menu.toast, menu::toastDone)
        }
    }

    ItemMenuHost(menu, onEdit, onViewCart = onCart, onCreateCollection)
}

@Composable
private fun OrderRow(
    link: LinkItem,
    selected: Boolean,
    selecting: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMore: () -> Unit,
) {
    val colors = StashistaTheme.colors
    val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(link.orderedAt ?: link.updatedAt))
    LinkRowShell(
        link, 64.dp, selected, onClick, onLongClick,
        trailing = {
            if (!selecting) IconButton(onMore, Modifier.size(Spacing.touchTarget)) {
                Icon(StashistaIcons.More, stringResource(R.string.orders_more), tint = colors.text)
            } else Box(Modifier.size(Spacing.s))
        },
    ) {
        if (!link.price.isNullOrBlank()) PriceLine(link)
        Text(stringResource(R.string.orders_ordered, date), style = MaterialTheme.typography.labelLarge, color = colors.text2)
    }
}
