package com.stashista.feature.cart

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.tabular
import com.stashista.core.model.LinkItem
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.SelectionState
import com.stashista.core.model.SiteNames
import com.stashista.core.model.SourceAbility
import com.stashista.core.ui.FolderPicker
import com.stashista.core.ui.LinkAction
import com.stashista.core.ui.LinkActionsSheet
import com.stashista.core.ui.LinkImage
import com.stashista.core.ui.SelectionTopBar
import com.stashista.core.ui.linkActionsFor
import com.stashista.core.ui.selectAll
import com.stashista.core.ui.selectionActionsFor
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PlainSheet
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.RowBox
import com.stashista.core.ui.toggle

internal enum class Picker { MOVE, TAGS }

/**
 * The long-press sheet and the folder sheet for [links] (the rows on screen). [menuFor] is the row held down.
 * The sheet has a text field, so tests reach it at ViewModel level only.
 */
@Composable
internal fun LinkMenus(
    menuFor: LinkItem?,
    picking: Pair<Picker, Set<Long>>?,
    abilities: Set<SourceAbility>,
    folders: List<String>,
    links: List<LinkItem>,
    ops: LinkOps,
    onMenuDone: () -> Unit,
    onPick: (Pair<Picker, Set<Long>>?) -> Unit,
) {
    menuFor?.let { link ->
        LinkActionsSheet(
            link, linkActionsFor(link, abilities),
            onAction = { perform(it, setOf(link.id), ops) { kind -> onPick(kind to setOf(link.id)) } },
            onEditTitle = { ops.editTitle(link.id, it) },
            onDismiss = onMenuDone,
        )
    }
    picking?.let { (kind, ids) ->
        FolderDialog(kind, folders, ops::createFolder, links.singleOrNull { it.id in ids }?.folderPath, onDismiss = { onPick(null) }) { paths ->
            if (kind == Picker.MOVE) ops.move(ids, paths.first()) else ops.addToFolders(ids, paths)
            onPick(null)
            ops.stopSelecting()
        }
    }
}

internal fun perform(action: LinkAction, ids: Set<Long>, ops: LinkOps, ask: (Picker) -> Unit) {
    when (action) {
        LinkAction.MOVE -> ask(Picker.MOVE)
        LinkAction.ADD_TO_FOLDERS -> ask(Picker.TAGS)
        else -> {
            ops.perform(action, ids)
            if (action == LinkAction.DELETE) ops.stopSelecting()
        }
    }
}

/** Replaces the top bar while rows are selected. [first] are the actions of this list; folders and delete follow. */
@Composable
internal fun SelectionBar(
    selection: SelectionState,
    links: List<LinkItem>,
    first: List<LinkAction>,
    abilities: Set<SourceAbility>,
    ops: LinkOps,
    onPick: (Pair<Picker, Set<Long>>) -> Unit,
) {
    val actions = first + selectionActionsFor(abilities)
    SelectionTopBar(
        selection, links.size,
        if (selection.selectedIds.isEmpty()) emptyList() else actions,
        onAction = { perform(it, selection.selectedIds, ops) { kind -> onPick(kind to selection.selectedIds) } },
        onSelectAll = { ops.setSelection(selection.selectAll(links.map { it.id })) },
        onClear = ops::stopSelecting,
    )
}

/** Folder choice as a bottom sheet: the picker scrolls inside it, the two buttons stay at the foot. */
@Composable
private fun FolderDialog(kind: Picker, folders: List<String>, onCreate: (String) -> Unit, mainFolder: String?, onDismiss: () -> Unit, onDone: (Set<String>) -> Unit) {
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    val multi = kind == Picker.TAGS
    val colors = StashistaTheme.colors
    PlainSheet(onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = Sizes.sheetStart, end = Sizes.sheetStart, top = Sizes.sheetTop, bottom = Sizes.sheetBottom),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            Text(
                stringResource(if (multi) R.string.links_tags_title else R.string.links_move_title),
                Modifier.semantics { heading() },
                color = colors.text,
                style = MaterialTheme.typography.titleSmall,
            )
            FolderPicker(
                folders, chosen, { chosen = it }, onCreate = onCreate, multi = multi,
                mainFolder = mainFolder.takeIf { multi }, modifier = Modifier.weight(1f, fill = false),
            )
            PrimaryButton(
                stringResource(if (multi) R.string.links_tags_confirm else R.string.links_move_confirm),
                { onDone(chosen) }, Modifier.fillMaxWidth(), enabled = chosen.isNotEmpty(),
            )
            OutlineButton(stringResource(android.R.string.cancel), onDismiss, Modifier.fillMaxWidth())
        }
    }
}

/** Picture, title, site and [content]; tap opens (or selects), long press opens the menu. [trailing] sits at the end. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LinkRowShell(
    link: LinkItem,
    imageSize: androidx.compose.ui.unit.Dp,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    trailing: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = StashistaTheme.colors
    val selectedText = stringResource(R.string.cart_selected)
    val openMenu = stringResource(R.string.cart_open_menu)
    RowBox(
        Modifier
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = openMenu, role = Role.Button)
            .semantics { if (selected) stateDescription = selectedText },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (selected) Modifier.background(colors.container) else Modifier)
                .padding(Spacing.m),
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            verticalAlignment = Alignment.Top,
        ) {
            LinkImage(link.imageUrl, link.domain, Modifier.size(imageSize).clip(StashistaTheme.shapes.tileImage))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(link.title, style = MaterialTheme.typography.titleSmall, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(SiteNames.nameOf(link.domain), style = MaterialTheme.typography.bodySmall, color = colors.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                content()
            }
            Box(Modifier.defaultMinSize(minWidth = Spacing.s)) { trailing() }
        }
    }
}

/** Price strip: sale price, struck-through original, "Sold out" or "Price n/a" (PARITY H01). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PriceLine(link: LinkItem) {
    val colors = StashistaTheme.colors
    val shown = PriceDisplay.shown(link.price, link.originalPrice)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.Center) {
        if (shown == null) {
            if (!link.soldOut) Text(stringResource(R.string.cart_price_na), style = MaterialTheme.typography.bodySmall, color = colors.text2)
        } else {
            Text((if (link.priceApprox) "~" else "") + shown.sale, style = MaterialTheme.typography.titleSmall.tabular(), color = colors.text)
            shown.original?.let {
                Text(it, style = MaterialTheme.typography.bodySmall.tabular(), color = colors.text2, textDecoration = TextDecoration.LineThrough)
            }
        }
        if (link.soldOut) Text(stringResource(R.string.cart_sold_out), style = MaterialTheme.typography.labelLarge, color = colors.error)
    }
}

internal fun SelectionState?.tap(id: Long, ops: LinkOps, open: () -> Unit) {
    if (this != null) ops.setSelection(toggle(id)) else open()
}
