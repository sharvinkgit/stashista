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
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Outcome
import com.stashista.core.model.SelectionState
import com.stashista.core.model.ShareConfig
import com.stashista.core.model.ShareTarget
import com.stashista.core.ui.share.AddToProfileSheet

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
    onCreateProfile: () -> Unit = {},
) {
    val colors = StashistaTheme.colors
    val count = selection.selectedIds.size
    var askDelete by remember { mutableStateOf(false) }
    val ask = LocalAskBeforeRemoving.current
    var own by remember { mutableStateOf<LinkAction?>(null) } // Share and Add to profile are done here, not by the screen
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
            IconButton({ when (action) { LinkAction.DELETE -> if (ask) askDelete = true else onAction(action); LinkAction.SHARE, LinkAction.ADD_TO_PROFILE -> own = action; else -> onAction(action) } }, Modifier.size(Spacing.touchTarget)) {
                Icon(action.icon(), action.text(), tint = if (action == LinkAction.DELETE) colors.error else colors.text)
            }
        }
    }
    // Deleting asks first unless "Ask before removing" is off; the links can be brought back from Recently removed.
    if (askDelete) StashistaDialog({ askDelete = false }) {
        DialogPanel(
            pluralStringResource(R.plurals.delete_links_title, count, count), stringResource(R.string.action_delete),
            { askDelete = false; onAction(LinkAction.DELETE) }, { askDelete = false },
        ) {
            Text(stringResource(R.string.delete_links_body), style = MaterialTheme.typography.bodyLarge, color = colors.text2)
        }
    }
    when (own) {
        LinkAction.SHARE -> SendSelection(selection.selectedIds) { own = null }
        LinkAction.ADD_TO_PROFILE -> AddToProfileSheet(selection.selectedIds, onCreateProfile, { own = null })
        else -> Unit
    }
}

/**
 * Sends the selected links as one plain message of "title, new line, address" pairs (PHASE4_DESIGN question 7), at
 * most [ShareConfig.MAX_SELECTION_SHARE], with no file. Needs the app services, so it is composed only when asked.
 */
@Composable
private fun SendSelection(ids: Set<Long>, onDone: () -> Unit) {
    val services = LocalAppServices.current
    val context = LocalContext.current
    LaunchedEffect(ids) {
        val links = ids.filter { it > 0 }.take(ShareConfig.MAX_SELECTION_SHARE).mapNotNull { services.links.get(it) }
        val text = links.joinToString("\n\n") { it.title + "\n" + it.url }
        val sent = links.isNotEmpty() && services.sender.sendText(text, null, ShareTarget.ANY_APP) is Outcome.Ok
        if (!sent) Toast.makeText(context, R.string.share_no_app, Toast.LENGTH_SHORT).show()
        onDone()
    }
}
