package com.stashista.feature.websites

import android.content.ClipboardManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.tabular
import com.stashista.core.model.AppServices
import com.stashista.core.model.CategoryMenu
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkSort
import com.stashista.core.model.Load
import com.stashista.core.model.RangeFilter
import com.stashista.core.model.SelectionState
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.StepRange
import com.stashista.core.model.WebsitesState
import com.stashista.core.ui.AddLinkDialog
import com.stashista.core.ui.CategoryButton
import com.stashista.core.ui.EmptyState
import com.stashista.core.ui.FilteredContent
import com.stashista.core.ui.FolderPicker
import com.stashista.core.ui.LinkAction
import com.stashista.core.ui.LinkActionsSheet
import com.stashista.core.ui.LinkTile
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.RangeKind
import com.stashista.core.ui.SearchField
import com.stashista.core.ui.SelectionChip
import com.stashista.core.ui.SelectionTopBar
import com.stashista.core.ui.SortButton
import com.stashista.core.ui.StepRangePanel
import com.stashista.core.ui.failureText
import com.stashista.core.ui.linkActionsFor
import com.stashista.core.ui.rememberStepRangeState
import com.stashista.core.ui.selectAll
import com.stashista.core.ui.selectionActionsFor

/** What a link can do from Websites: the library's abilities without Copy out. Share is one plain link, so not in bulk. */
private val LinkAbilities = setOf(SourceAbility.EDIT_LINKS, SourceAbility.ORGANIZE, SourceAbility.SHARE)
private val BulkAbilities = LinkAbilities - SourceAbility.SHARE
private const val SHOWN_QUERY = 40

/** What the page asks its screen to do. */
internal class WebsitesActions(
    val onQuery: (String) -> Unit = {},
    val onSort: (LinkSort) -> Unit = {},
    val onCategory: (String) -> Unit = {},
    val onRange: (StepRange) -> Unit = {},
    val onCurrency: (String) -> Unit = {},
    val onLinkAction: (LinkAction, LinkItem) -> Unit = { _, _ -> },
    val onEditTitle: (LinkItem, String) -> Unit = { _, _ -> },
    val onStartSelect: () -> Unit = {},
    val onToggle: (Long) -> Unit = {},
    val onSelectAll: (Collection<Long>) -> Unit = {},
    val onClearSelection: () -> Unit = {},
    val onSelectionAction: (LinkAction, Set<Long>) -> Unit = { _, _ -> },
    val onAddLink: () -> Unit = {},
    val onResetFilters: () -> Unit = {},
    val onResetRange: () -> Unit = {},
    val onRetry: () -> Unit = {},
)

private data class MoveRequest(val ids: Set<Long>, val multi: Boolean, val main: String?)

/** The Websites tab, built from [services]. */
@Composable
fun WebsitesScreen(services: AppServices, modifier: Modifier = Modifier) {
    val vm: WebsitesViewModel = viewModel(factory = viewModelFactory { initializer { WebsitesViewModel(services, createSavedStateHandle()) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val typed by vm.typed.collectAsStateWithLifecycle()
    val selecting by vm.selecting.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.watchShops() }

    var moving by remember { mutableStateOf<MoveRequest?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }

    val actions = remember(vm) {
        WebsitesActions(
            onQuery = vm::setQuery, onSort = vm::setSort, onCategory = vm::setCategory, onRange = vm::setRange,
            onCurrency = vm::setCurrency,
            onLinkAction = { action, link ->
                when (action) {
                    LinkAction.MOVE -> moving = MoveRequest(setOf(link.id), false, null)
                    LinkAction.ADD_TO_FOLDERS -> moving = MoveRequest(setOf(link.id), true, link.folderPath)
                    else -> vm.act(action, link)
                }
            },
            onEditTitle = vm::editTitle, onStartSelect = vm::startSelecting, onToggle = vm::toggle,
            onSelectAll = vm::selectAll, onClearSelection = vm::clearSelection,
            onSelectionAction = { action, _ ->
                when (action) {
                    LinkAction.MOVE -> moving = MoveRequest(vm.selectedIds(), false, null)
                    LinkAction.ADD_TO_FOLDERS -> moving = MoveRequest(vm.selectedIds(), true, null)
                    LinkAction.DELETE -> deleting = true
                    else -> Unit
                }
            },
            onAddLink = { adding = true },
            onResetFilters = vm::showAll, onResetRange = vm::clearRange, onRetry = vm::retry,
        )
    }

    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(notice) {
        val text = when (val n = notice) {
            null -> return@LaunchedEffect
            Notice.Saved -> context.getString(R.string.websites_notice_saved)
            is Notice.AlreadySaved -> context.getString(R.string.websites_notice_already, n.title)
            is Notice.Problem -> failureText(n.reason)
        }
        vm.noticeShown()
        snackbar.showSnackbar(text)
    }

    Box(modifier.fillMaxSize()) {
        WebsitesContent(state, typed, selecting, selection, actions)
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    moving?.let { request ->
        FolderChoiceDialog(
            folders = folders, multi = request.multi, mainFolder = request.main,
            onCreate = vm::createFolder,
            onConfirm = { chosen ->
                if (request.multi) vm.addToFolders(request.ids, chosen) else chosen.firstOrNull()?.let { vm.moveTo(request.ids, it) }
                moving = null
                vm.clearSelection()
            },
            onDismiss = { moving = null },
        )
    }
    if (deleting) {
        val count = vm.selectedIds().size
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(pluralStringResource(R.plurals.websites_delete_title, count, count)) },
            text = { Text(stringResource(R.string.websites_delete_body)) },
            confirmButton = {
                TextButton({ deleting = false; vm.deleteSelected() }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                    Text(stringResource(R.string.websites_delete), color = StashistaTheme.colors.error)
                }
            },
            dismissButton = {
                TextButton({ deleting = false }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.websites_cancel)) }
            },
        )
    }
    if (adding) {
        val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
        AddLinkDialog(
            clipboardHasText = clipboard?.hasPrimaryClip() == true,
            // Read only when Paste is tapped, so Android shows no clipboard notice on open (FIX-17).
            readClipboard = { clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString() },
            onAdd = { url, title -> adding = false; vm.add(url, title) },
            onDismiss = { adding = false },
        )
    }
}

/** Stateless page. [state] is what the view model made of the library; [typed] is the search box text. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WebsitesContent(
    state: WebsitesState,
    typed: String,
    selecting: Boolean,
    selection: SelectionState,
    actions: WebsitesActions,
    modifier: Modifier = Modifier,
) {
    val menu = state.menu.localized()
    val sites = (state.sites as? Load.Ready)?.value.orEmpty()
    val shownIds = remember(sites) { sites.map { it.id } }
    val ticked = remember(selection, shownIds) { SelectionState(selection.selectedIds.filterTo(HashSet()) { it in shownIds }) }
    Column(modifier.fillMaxSize()) {
        if (selecting) {
            SelectionTopBar(
                ticked, shownIds.size, selectionActionsFor(BulkAbilities),
                onAction = { actions.onSelectionAction(it, ticked.selectedIds) },
                onSelectAll = { actions.onSelectAll(shownIds) },
                onClear = actions.onClearSelection,
            )
        } else {
            TitleBar(menu, actions.onCategory)
        }
        LoadContent(
            state.sites, actions.onRetry, stringResource(R.string.websites_load_error),
            isEmpty = { false }, empty = {}, Modifier.weight(1f, fill = true),
        ) { list ->
            val total = menu.options.firstOrNull { it.key == KEY_ALL }?.count ?: list.size
            Page(state, menu, list, total, typed, selecting, selection, actions)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Page(
    state: WebsitesState,
    menu: CategoryMenu,
    list: List<LinkItem>,
    total: Int,
    typed: String,
    selecting: Boolean,
    selection: SelectionState,
    actions: WebsitesActions,
) {
    var priceOpen by rememberSaveable { mutableStateOf(false) }
    val price = state.price
    val narrowed = price != null && !price.scale.isFull
    Column(Modifier.fillMaxSize()) {
        if (total > 0) {
            if (!selecting) {
                SearchField(typed, actions.onQuery, stringResource(R.string.websites_search), Modifier.padding(horizontal = Spacing.screenEdge))
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = Spacing.screenEdge, vertical = Spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    SortButton(state.sort, actions.onSort, options = WebsiteSorts)
                    if (price != null) {
                        TextButton({ priceOpen = !priceOpen }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                            Icon(StashistaIcons.Filter, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.websites_price), Modifier.padding(start = Spacing.xs))
                        }
                    }
                    if (list.isNotEmpty()) {
                        TextButton(actions.onStartSelect, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                            Text(stringResource(R.string.websites_select))
                        }
                    }
                }
            }
            if (price != null && priceOpen && !selecting) {
                PricePanel(price, actions, { priceOpen = false }, Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.xs))
            }
            if (list.size < total && list.isNotEmpty()) {
                Text(
                    pluralStringResource(R.plurals.websites_showing, total, list.size, total),
                    Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.xs).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall.tabular(), color = StashistaTheme.colors.text2,
                )
            }
        }
        val key = listOf(state.query, state.sort, menu.selectedKey, price?.scale, price?.currency)
        FilteredContent(key, Modifier.weight(1f, fill = true)) {
            when {
                total == 0 -> EmptyState(
                    stringResource(R.string.websites_empty_title), stringResource(R.string.websites_empty_body),
                    actionLabel = stringResource(R.string.websites_add_link), onAction = actions.onAddLink,
                )
                list.isEmpty() -> NoMatch(state, menu, narrowed, actions)
                else -> SiteGrid(list, state, selecting, selection, actions)
            }
        }
    }
}

@Composable
private fun NoMatch(state: WebsitesState, menu: CategoryMenu, narrowed: Boolean, actions: WebsitesActions) {
    val chosen = menu.options.firstOrNull { it.key == menu.selectedKey }
    when {
        state.query.isNotBlank() -> EmptyState(
            stringResource(R.string.websites_no_site_title, state.query.take(SHOWN_QUERY)), stringResource(R.string.websites_no_site_body),
            actionLabel = stringResource(R.string.websites_clear_search), onAction = { actions.onQuery("") },
        )
        narrowed -> EmptyState(
            stringResource(R.string.websites_no_range_title), stringResource(R.string.websites_no_range_body),
            actionLabel = stringResource(R.string.websites_reset), onAction = actions.onResetRange,
        )
        else -> EmptyState(
            stringResource(R.string.websites_nothing_in_title, chosen?.label.orEmpty()), stringResource(R.string.websites_nothing_in_body),
            actionLabel = stringResource(R.string.websites_show_all), onAction = actions.onResetFilters,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SiteGrid(list: List<LinkItem>, state: WebsitesState, selecting: Boolean, selection: SelectionState, actions: WebsitesActions) {
    var menuFor by remember { mutableStateOf<LinkItem?>(null) }
    val badges = remember(list, state.ranges) {
        list.mapNotNull { link ->
            if (link.category != LinkCategory.WEBSITE) null else siteRangeFor(state.ranges, link.domain)?.let { link.id to rangeBadge(it) }
        }.toMap()
    }
    val width = LocalConfiguration.current.screenWidthDp.dp
    LazyVerticalGrid(
        StashistaTheme.grid.tiles(width),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Spacing.screenEdge),
        horizontalArrangement = Arrangement.spacedBy(Spacing.gridGap),
        verticalArrangement = Arrangement.spacedBy(Spacing.gridGap),
    ) {
        items(list, key = { it.id }) { link ->
            Box(Modifier.fillMaxWidth()) {
                LinkTile(
                    link,
                    onClick = { if (selecting) actions.onToggle(link.id) else actions.onLinkAction(LinkAction.OPEN, link) },
                    Modifier.fillMaxWidth(),
                    selected = link.id in selection.selectedIds,
                    onLongClick = { if (selecting) actions.onToggle(link.id) else menuFor = link },
                )
                badges[link.id]?.let { RangeBadge(it, Modifier.align(Alignment.TopEnd).padding(Spacing.m)) }
            }
        }
    }
    menuFor?.let { link ->
        LinkActionsSheet(
            link, linkActionsFor(link, LinkAbilities),
            onAction = { actions.onLinkAction(it, link) },
            onEditTitle = { actions.onEditTitle(link, it) },
            onDismiss = { menuFor = null },
        )
    }
}

/** F16: the price range of the shop, on the picture. */
@Composable
private fun RangeBadge(text: String, modifier: Modifier = Modifier) {
    val colors = StashistaTheme.colors
    val description = stringResource(R.string.websites_range_badge, text)
    Text(
        text,
        modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(colors.surface)
            .padding(horizontal = Spacing.s, vertical = Spacing.xs)
            .clearAndSetSemantics { contentDescription = description },
        style = MaterialTheme.typography.labelSmall.tabular(), color = colors.text, maxLines = 1,
    )
}

@Composable
private fun TitleBar(menu: CategoryMenu, onCategory: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = Spacing.screenEdge, end = Spacing.xs).defaultMinSize(minHeight = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            // The title never shrinks; the chosen list shortens first (DESIGN.md section 5).
            Text(
                stringResource(R.string.websites_title), Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall, color = StashistaTheme.colors.text, maxLines = 1,
            )
            Spacer(Modifier.width(Spacing.s))
            SelectionChip(menu, Modifier.weight(1f, fill = false))
        }
        CategoryButton(menu, onSelect = { onCategory(it.key) })
    }
}

@Composable
private fun PricePanel(price: RangeFilter, actions: WebsitesActions, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val rangeState = rememberStepRangeState(price.scale.stops, actions.onRange)
    // The panel closes and opens again; the range the page applies is kept, so the handles start there.
    LaunchedEffect(Unit) { rangeState.range = price.scale }
    StepRangePanel(
        rangeState.range, RangeKind.PRICE, { rangeState.range = it }, rangeState::reset, onDone, modifier,
        currency = price.currency, currencies = price.currencies, onCurrency = actions.onCurrency,
    )
}

/** Move to folder (one) or Add to other folders (several). A folder made here is told to [onCreate]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FolderChoiceDialog(
    folders: List<String>,
    multi: Boolean,
    mainFolder: String?,
    onCreate: (String) -> Unit,
    onConfirm: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    val colors = StashistaTheme.colors
    BasicAlertDialog(onDismissRequest = onDismiss, Modifier.padding(horizontal = Spacing.xl)) {
        Surface(shape = StashistaTheme.shapes.menu, color = colors.surface, contentColor = colors.text) {
            Column(Modifier.padding(Spacing.xxl), verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
                Text(
                    stringResource(if (multi) R.string.websites_pick_add else R.string.websites_pick_move),
                    Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall,
                )
                FolderPicker(folders, chosen, { chosen = it }, onCreate, Modifier.heightIn(max = 360.dp), multi, mainFolder)
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Spacing.s, Alignment.End)) {
                    TextButton(onDismiss, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.websites_cancel)) }
                    TextButton(
                        { onConfirm(chosen.filterNotTo(HashSet()) { it.equals(mainFolder, true) }) },
                        Modifier.defaultMinSize(minHeight = Spacing.touchTarget),
                        enabled = chosen.any { !it.equals(mainFolder, true) },
                    ) { Text(stringResource(R.string.websites_pick_confirm)) }
                }
            }
        }
    }
}

/** The words for "all" and "social" come from resources; the view model leaves them empty. */
@Composable
private fun CategoryMenu.localized(): CategoryMenu {
    val all = stringResource(R.string.websites_all)
    val social = stringResource(R.string.websites_social)
    return copy(options = options.map { if (it.key == KEY_ALL) it.copy(label = all) else if (it.key == KEY_SOCIAL) it.copy(label = social) else it })
}
