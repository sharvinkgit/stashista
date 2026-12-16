package com.stashista.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.SelectionState

fun SelectionState.selectAll(ids: Collection<Long>) = SelectionState(ids.toSet())

/**
 * Replaces the top bar while links are selected: cancel, "n selected", Select all, then one 48 dp button per action.
 * It wraps instead of squeezing at 200% text. [total] is how many links the list shows.
 */
@Composable
fun SelectionTopBar(
    selection: SelectionState,
    total: Int,
    actions: List<LinkAction>,
    onAction: (LinkAction) -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StashistaTheme.colors
    val count = selection.selectedIds.size
    var askDelete by remember { mutableStateOf(false) }
    FlowRow(
        modifier.fillMaxWidth().padding(horizontal = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClear, Modifier.size(Spacing.touchTarget)) { Icon(StashistaIcons.Close, stringResource(R.string.selection_cancel), tint = colors.text) }
        Text(
            pluralStringResource(R.plurals.selection_count, count, count),
            Modifier.padding(horizontal = Spacing.xs).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleMedium, color = colors.text,
        )
        TextButton(onSelectAll, Modifier.defaultMinSize(minHeight = Spacing.touchTarget), enabled = count < total) {
            Text(stringResource(R.string.selection_select_all))
        }
        actions.forEach { action ->
            IconButton({ if (action == LinkAction.DELETE) askDelete = true else onAction(action) }, Modifier.size(Spacing.touchTarget)) {
                Icon(action.icon(), action.text(), tint = if (action == LinkAction.DELETE) colors.error else colors.text)
            }
        }
    }
    // Deleting several links always asks first, like the single-link sheet (one tap must not remove many).
    if (askDelete) StashistaDialog({ askDelete = false }) {
        DialogPanel(
            pluralStringResource(R.plurals.delete_links_title, count, count), stringResource(R.string.action_delete),
            { askDelete = false; onAction(LinkAction.DELETE) }, { askDelete = false },
        ) {
            Text(stringResource(R.string.delete_links_body), style = MaterialTheme.typography.bodyLarge, color = colors.text2)
        }
    }
}
