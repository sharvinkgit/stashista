package com.stashista.core.ui

import androidx.annotation.StringRes
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.tabular
import com.stashista.core.model.FolderNode
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderSource
import com.stashista.core.model.FolderTree
import com.stashista.core.model.Load
import com.stashista.core.model.SourceAbility

/** What the folder menu and long-press ask for (D22). The screen opens the dialog; see [FolderNameDialog]. */
enum class FolderAction(@StringRes val label: Int) {
    NEW_SUBFOLDER(R.string.browse_new_subfolder),
    RENAME(R.string.folder_rename),
    MOVE(R.string.picker_move),
    DELETE(R.string.action_delete),
}

/** What the browser keeps for the user: open folders, the search text and "Show empty folders". Survives rotation. */
@Stable
class FolderBrowserState(expanded: Set<String> = emptySet(), query: String = "", showEmpty: Boolean = false) {
    var expanded by mutableStateOf(expanded)
    var query by mutableStateOf(query)
    var showEmpty by mutableStateOf(showEmpty)

    fun toggle(path: String) {
        val has = expanded.any { it.equals(path, true) }
        expanded = if (has) expanded.filterNotTo(LinkedHashSet()) { it.equals(path, true) } else expanded + path
    }

    /** D23: call after a rename ([to] = new path) or a delete (null) so open folders stay open. */
    fun followed(from: String, to: String?) { expanded = expanded.followRename(from, to) }

    companion object {
        val Saver = listSaver<FolderBrowserState, Any>(
            save = { listOf(it.expanded.toList(), it.query, it.showEmpty) },
            restore = {
                @Suppress("UNCHECKED_CAST")
                FolderBrowserState((it[0] as List<String>).toSet(), it[1] as String, it[2] as Boolean)
            },
        )
    }
}

@Composable
fun rememberFolderBrowserState(): FolderBrowserState = rememberSaveable(saver = FolderBrowserState.Saver) { FolderBrowserState() }

/**
 * The folder tree of any [FolderSource] (library, profile, preview). Folder editing shows only when the source has
 * [SourceAbility.EDIT_FOLDERS]. [onSourceGone] runs when the source itself was deleted (leave the screen).
 */
@Composable
fun FolderBrowser(
    source: FolderSource,
    onOpen: (String) -> Unit,
    onAction: (FolderAction, String) -> Unit,
    onNewFolder: (name: String) -> Unit,
    modifier: Modifier = Modifier,
    state: FolderBrowserState = rememberFolderBrowserState(),
    onSourceGone: () -> Unit = {},
) {
    var attempt by remember { mutableIntStateOf(0) }
    val tree by remember(source, attempt) { source.observeTree().asLoad() }.collectAsState(Load.Loading)
    LaunchedEffect(source) { source.observeInfo().collect { if (it == null) onSourceGone() } }
    (tree as? Load.Ready)?.let { ready -> LaunchedEffect(ready.value) { state.expanded = state.expanded.onlyExisting(ready.value.nodes) } }
    LoadContent(
        tree, { attempt++ }, stringResource(R.string.browse_error), isEmpty = { false }, empty = {}, modifier = modifier,
    ) { loaded ->
        FolderBrowserContent(
            loaded, state.expanded, state.query, state.showEmpty,
            canEdit = SourceAbility.EDIT_FOLDERS in source.abilities,
            onToggle = state::toggle,
            onExpandAll = { state.expanded = expandablePaths(visibleFolders(loaded.nodes, state.showEmpty)) },
            onCollapseAll = { state.expanded = emptySet() },
            onQuery = { state.query = it },
            onShowEmpty = { state.showEmpty = it },
            onOpen = onOpen, onAction = onAction, onNewFolder = onNewFolder,
        )
    }
}

/** Stateless tree: search, summary, expand and collapse all, the empty-folder switch and the folder rows. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FolderBrowserContent(
    tree: FolderTree,
    expanded: Set<String>,
    query: String,
    showEmpty: Boolean,
    canEdit: Boolean,
    onToggle: (String) -> Unit,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    onQuery: (String) -> Unit,
    onShowEmpty: (Boolean) -> Unit,
    onOpen: (String) -> Unit,
    onAction: (FolderAction, String) -> Unit,
    onNewFolder: (name: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StashistaTheme.colors
    val shown by remember(tree, showEmpty) { derivedStateOf { visibleFolders(tree.nodes, showEmpty) } }
    val searching = query.isNotBlank()
    val rows by remember(shown, expanded, query) {
        derivedStateOf {
            if (searching) searchFolders(shown, query).map { FolderRow(it, 0, it.path.folderName(), 0, false, emptyList()) }
            else folderRows(shown, expanded)
        }
    }
    Column(modifier.fillMaxWidth()) {
        SearchField(query, onQuery, stringResource(R.string.browse_search), Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.xs))
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.screenEdge),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            val n = shown.size
            Text(
                "${folders(n)} · ${links(tree.linkCount)}",
                Modifier.padding(end = Spacing.s), style = MaterialTheme.typography.bodySmall.tabular(), color = colors.text2,
            )
            if (!searching) {
                TextButton(onExpandAll, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.browse_expand_all)) }
                TextButton(onCollapseAll, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.browse_collapse_all)) }
            }
        }
        Row(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.touchTarget)
                .toggleable(showEmpty, role = Role.Switch, onValueChange = onShowEmpty)
                .padding(horizontal = Spacing.screenEdge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.browse_show_empty), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = colors.text)
            Switch(showEmpty, null)
        }
        when {
            shown.isEmpty() -> EmptyState(
                stringResource(R.string.browse_none_title), stringResource(R.string.browse_none_body),
                actionLabel = if (canEdit) stringResource(R.string.folder_new_title) else null, onAction = { onNewFolder("") },
            )
            searching && rows.isEmpty() -> EmptyState(
                stringResource(R.string.browse_no_match, query.trim()), stringResource(R.string.browse_no_match_body),
                actionLabel = if (canEdit) stringResource(R.string.browse_create, query.trim()) else null, onAction = { onNewFolder(query.trim()) },
            )
            else -> LazyColumn(Modifier.fillMaxWidth()) {
                items(rows, key = { it.node.path.lowercase() }) { row ->
                    FolderRowItem(row, searching, canEdit, onToggle, onOpen, onAction)
                }
            }
        }
    }
}

@Composable
private fun folders(n: Int) = pluralStringResource(R.plurals.impact_folders, n, n)

@Composable
private fun links(n: Int) = pluralStringResource(R.plurals.impact_links, n, n)

/** One folder: name, subtitle, count, menu and arrow. Children indent 24 dp a level; the row is 56 dp or more. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FolderRowItem(
    row: FolderRow,
    showPath: Boolean,
    canEdit: Boolean,
    onToggle: (String) -> Unit,
    onOpen: (String) -> Unit,
    onAction: (FolderAction, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StashistaTheme.colors
    val node = row.node
    var menu by remember { mutableStateOf(false) }
    val menuLabel = stringResource(R.string.browse_menu)
    val name = shownFolderName(node.path, row.name)
    val parent = node.path.parentFolder()
    val subtitle = listOfNotNull(
        if (showPath && parent != null) shownFolderPath(parent) else null,
        if (node.creatorCount > 0) pluralStringResource(R.plurals.browse_creators, node.creatorCount, node.creatorCount) else null,
        if (!showPath && row.folders > 0) folders(row.folders) else null,
        if (node.totalLinks == 0 && node.origin == FolderOrigin.USER) stringResource(R.string.browse_empty_yours) else null,
    ).joinToString(" · ")
    val preview = row.preview.map { "${shownFolderName("${node.path}/${it.first}", it.first)} ${it.second}" }.joinToString(" · ")
    val hasChildren = !showPath && (row.expanded || row.folders > 0)
    val spoken = listOf(name, links(node.totalLinks), subtitle).filter { it.isNotEmpty() }.joinToString(", ")
    Row(
        modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).padding(start = Spacing.xs + 24.dp * row.depth),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 56.dp)
                .clip(StashistaTheme.shapes.button)
                .combinedClickable(
                    onClick = { onOpen(node.path) },
                    onLongClick = if (canEdit) ({ menu = true }) else null,
                    onLongClickLabel = menuLabel,
                    role = Role.Button,
                )
                .semantics(mergeDescendants = true) { contentDescription = spoken }
                .padding(horizontal = Spacing.s, vertical = Spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(folderIcon(row.name), null, Modifier.size(Spacing.icon), tint = colors.primary)
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotEmpty()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.text2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (preview.isNotEmpty()) {
                    Text(preview, style = MaterialTheme.typography.bodySmall, color = colors.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(node.totalLinks.toString(), style = MaterialTheme.typography.labelLarge.tabular(), color = colors.text2)
        }
        if (canEdit) {
            Box {
                IconButton({ menu = true }, Modifier.size(Spacing.touchTarget)) {
                    Icon(StashistaIcons.More, stringResource(R.string.browse_menu_for, name), tint = colors.text2)
                }
                DropdownMenu(menu, { menu = false }, shape = StashistaTheme.shapes.menu) {
                    ScaledText {
                        FolderAction.entries.forEach { action ->
                            MenuTextRow(stringResource(action.label), action == FolderAction.DELETE) { menu = false; onAction(action, node.path) }
                        }
                    }
                }
            }
        }
        if (hasChildren) {
            IconButton({ onToggle(node.path) }, Modifier.size(Spacing.touchTarget)) {
                Icon(
                    if (row.expanded) StashistaIcons.ChevronUp else StashistaIcons.ChevronDown,
                    stringResource(if (row.expanded) R.string.browse_collapse else R.string.browse_expand, name),
                    tint = colors.text2,
                )
            }
        } else if (!showPath) Box(Modifier.size(Spacing.touchTarget))
    }
}

@Composable
internal fun MenuTextRow(label: String, danger: Boolean, onClick: () -> Unit) {
    val colors = StashistaTheme.colors
    Text(
        label,
        Modifier
            .defaultMinSize(minWidth = 200.dp, minHeight = Spacing.touchTarget)
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.l, vertical = Spacing.m),
        style = MaterialTheme.typography.bodyLarge,
        color = if (danger) colors.error else colors.text,
    )
}
