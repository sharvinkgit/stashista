package com.stashista.feature.home

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.Elevation
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.HomeState
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.SelectionState
import com.stashista.core.model.SourceAbility
import com.stashista.core.ui.AddLinkDialog
import com.stashista.core.ui.CategoryButton
import com.stashista.core.ui.EmptyState
import com.stashista.core.ui.FolderPicker
import com.stashista.core.ui.LinkAction
import com.stashista.core.ui.LinkActionsSheet
import com.stashista.core.ui.LinkTile
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.ProcessingBanner
import com.stashista.core.ui.SearchField
import com.stashista.core.ui.SelectionChip
import com.stashista.core.ui.SelectionTopBar
import com.stashista.core.ui.SortButton
import com.stashista.core.ui.failureText
import com.stashista.core.ui.linkActionsFor
import com.stashista.core.ui.selectAll
import com.stashista.core.ui.selectionActionsFor
import com.stashista.core.ui.toggle

@Composable
fun HomeScreen(services: AppServices, nav: AppNavigator) {
    val vm: HomeViewModel = viewModel(factory = viewModelFactory { initializer { HomeViewModel(services, createSavedStateHandle()) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    HomeContent(
        state, selection, vm.abilities, folders, problem, vm,
        onBrowser = { nav.openBrowser() },
        onOpenFolder = { nav.openFolders(FolderSourceRef.Library, it) },
    )
}

private enum class Picker { MOVE, TAGS }

/** The screen without its services, so tests and screenshots can feed it any state. [selection] null = not selecting. */
@Composable
internal fun HomeContent(
    state: HomeState,
    selection: SelectionState?,
    abilities: Set<SourceAbility>,
    folders: List<String>,
    problem: Failure?,
    actions: HomeActions,
    onBrowser: () -> Unit,
    onOpenFolder: (String) -> Unit,
) {
    val colors = StashistaTheme.colors
    val context = LocalContext.current
    var menuFor by remember { mutableStateOf<LinkItem?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var picking by remember { mutableStateOf<Pair<Picker, Set<Long>>?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val problemText = problem?.let { failureText(it) }
    LaunchedEffect(problemText) {
        if (problemText != null) {
            snackbar.showSnackbar(problemText)
            actions.problemShown()
        }
    }
    BackHandler(enabled = selection != null) { actions.stopSelecting() }

    val picked = state.menu.options.firstOrNull { it.key == state.menu.selectedKey }
    val links = (state.links as? Load.Ready)?.value
    // Library abilities, except multi-share: that opens with profile sharing (P4).
    val bulk = selectionActionsFor(abilities).filter { it != LinkAction.SHARE }

    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (selection != null) {
                SelectionTopBar(
                    selection, links?.size ?: 0,
                    if (selection.selectedIds.isEmpty()) emptyList() else bulk,
                    onAction = { perform(it, selection.selectedIds, actions) { picking = it to selection.selectedIds } },
                    onSelectAll = { actions.setSelection(selection.selectAll(links.orEmpty().map { it.id })) },
                    onClear = actions::stopSelecting,
                )
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(start = Spacing.screenEdge, end = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Text(stringResource(R.string.home_title), style = MaterialTheme.typography.headlineSmall, color = colors.text)
                    Box(Modifier.weight(1f)) { SelectionChip(state.menu) }
                    IconButton(onBrowser, Modifier.size(Spacing.touchTarget)) {
                        Icon(StashistaIcons.Browser, stringResource(R.string.home_browser), tint = colors.text)
                    }
                    IconButton(actions::startSelecting, Modifier.size(Spacing.touchTarget), enabled = !links.isNullOrEmpty()) {
                        Icon(StashistaIcons.CheckCircle, stringResource(R.string.home_select), tint = colors.text)
                    }
                    IconButton(actions::sync, Modifier.size(Spacing.touchTarget), enabled = !state.processing.running) {
                        Icon(StashistaIcons.Sync, stringResource(R.string.home_sync), tint = colors.text)
                    }
                    CategoryButton(state.menu, { actions.select(it.key) })
                }
            }
            if (state.totalLinks > 0) {
                SearchField(
                    state.query, actions::setQuery, stringResource(R.string.home_search),
                    Modifier.padding(horizontal = Spacing.screenEdge),
                )
            }
            ProcessingBanner(state.processing, state.waiting, actions::sync, actions::noticeShown)
            if (!links.isNullOrEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Spacing.screenEdge),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val folder = picked?.takeIf { it.key.startsWith(FOLDER_PREFIX) }?.folderPath
                    if (folder != null) {
                        TextButton({ onOpenFolder(folder) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                            Text(stringResource(R.string.home_open_folder))
                            Icon(StashistaIcons.ChevronRight, null, Modifier.size(18.dp))
                        }
                    }
                    Box(Modifier.weight(1f))
                    SortButton(state.sort, actions::setSort, options = HomeSorts)
                }
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val gridState = rememberLazyGridState()
                // Back to the top when the list, sort or search changes.
                LaunchedEffect(state.menu.selectedKey, state.sort, state.query) { gridState.scrollToItem(0) }
                LoadContent(
                    state.links, actions::retry, stringResource(R.string.home_error),
                    isEmpty = { it.isEmpty() },
                    empty = { Empty(state, actions) { adding = true } },
                    Modifier.fillMaxSize(),
                ) { list ->
                    LazyVerticalGrid(
                        if (LocalDensity.current.fontScale >= 1.5f) GridCells.Adaptive(156.dp) else StashistaTheme.grid.tiles(maxWidth), // 2 across at big text (DESIGN.md section 10)
                        Modifier.fillMaxSize(), gridState,
                        contentPadding = PaddingValues(Spacing.screenEdge, Spacing.xs, Spacing.screenEdge, 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.gridGap),
                        verticalArrangement = Arrangement.spacedBy(Spacing.gridGap),
                    ) {
                        items(list, key = { it.id }) { link ->
                            val chosen = selection != null && link.id in selection.selectedIds
                            LinkTile(
                                link,
                                onClick = {
                                    if (selection != null) actions.setSelection(selection.toggle(link.id))
                                    else actions.perform(LinkAction.OPEN, setOf(link.id))
                                },
                                selected = chosen,
                                onLongClick = {
                                    if (selection != null) actions.setSelection(selection.toggle(link.id)) else menuFor = link
                                },
                            )
                        }
                    }
                }
            }
        }
        if (selection == null) {
            ExtendedFloatingActionButton(
                { adding = true },
                Modifier.align(Alignment.BottomEnd).padding(Spacing.screenEdge),
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
                shape = StashistaTheme.shapes.button,
                elevation = androidx.compose.material3.FloatingActionButtonDefaults.elevation(Elevation.addButton, Elevation.addButton, Elevation.addButton, Elevation.addButton),
            ) {
                Icon(StashistaIcons.Add, null)
                Text(stringResource(R.string.home_add), Modifier.padding(start = Spacing.s))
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
        FolderDialog(kind, folders, actions::createFolder, mainFolder = links?.singleOrNull { it.id in ids }?.folderPath, onDismiss = { picking = null }) { paths ->
            if (kind == Picker.MOVE) actions.move(ids, paths.first()) else actions.addToFolders(ids, paths)
            picking = null
            actions.stopSelecting()
        }
    }
}

private fun clipboard(context: Context) = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

private fun perform(action: LinkAction, ids: Set<Long>, actions: HomeActions, ask: (Picker) -> Unit) {
    when (action) {
        LinkAction.MOVE -> ask(Picker.MOVE)
        LinkAction.ADD_TO_FOLDERS -> ask(Picker.TAGS)
        else -> {
            actions.perform(action, ids)
            if (action == LinkAction.DELETE) actions.stopSelecting()
        }
    }
}

@Composable
private fun Empty(state: HomeState, actions: HomeActions, onAdd: () -> Unit) {
    val picked = state.menu.options.firstOrNull { it.key == state.menu.selectedKey }
    val label = picked?.label.orEmpty()
    val inList = state.menu.selectedKey != KEY_ALL
    when {
        state.totalLinks == 0 -> EmptyState(
            stringResource(R.string.home_empty_title), stringResource(R.string.home_empty_body),
            actionLabel = stringResource(R.string.home_empty_action), onAction = onAdd,
        )
        state.query.isNotBlank() -> EmptyState(
            if (inList) stringResource(R.string.home_no_results_in, label) else stringResource(R.string.home_no_results),
            stringResource(R.string.home_no_results_body, state.query.trim()),
            actionLabel = if (inList) stringResource(R.string.home_search_all) else stringResource(R.string.home_clear_search),
            onAction = { if (inList) actions.select(KEY_ALL) else actions.setQuery("") },
        )
        else -> EmptyState(
            stringResource(R.string.home_nothing_in, label), stringResource(R.string.home_nothing_in_body),
            actionLabel = stringResource(R.string.home_show_all), onAction = { actions.select(KEY_ALL) },
        )
    }
}

@Composable
private fun FolderDialog(kind: Picker, folders: List<String>, onCreate: (String) -> Unit, mainFolder: String?, onDismiss: () -> Unit, onDone: (Set<String>) -> Unit) {
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    val multi = kind == Picker.TAGS
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (multi) R.string.home_tags_title else R.string.home_move_title)) },
        text = {
            FolderPicker(folders, chosen, { chosen = it }, onCreate = onCreate, multi = multi, mainFolder = mainFolder.takeIf { multi })
        },
        confirmButton = {
            TextButton({ onDone(chosen) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget), enabled = chosen.isNotEmpty()) {
                Text(stringResource(if (multi) R.string.home_tags_confirm else R.string.home_move_confirm))
            }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}
