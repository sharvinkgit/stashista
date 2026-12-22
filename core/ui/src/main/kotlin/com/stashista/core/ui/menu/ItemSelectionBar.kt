package com.stashista.core.ui.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.LinkItem
import com.stashista.core.ui.LocalAppServices
import com.stashista.core.ui.R

/**
 * Takes the header's place while items are ticked. [visible] are the items the list shows now. Its questions and
 * sheets are drawn by [ItemMenuHost], so the screen needs both.
 */
@Composable
fun ItemSelectionBar(
    state: ItemMenuState,
    visible: List<LinkItem>,
    modifier: Modifier = Modifier,
    inCart: Boolean = false,
    ordered: Boolean = false,
) {
    val services = LocalAppServices.current
    val context = LocalContext.current.applicationContext
    val actions = remember(state, services) { ItemActions(services, context, state) }
    val abilities = remember(state.source) { services.folderSources.open(state.source).abilities.forMenu(state.source) }
    val ticked = visible.filter { it.id in state.selection.selectedIds }
    SelectionPanel(
        state.selection.selectedIds.size,
        // Nothing ticked: nothing to act on yet.
        if (ticked.isEmpty()) emptyList() else listRows(inCart, ordered, abilities) + selectionRows(ticked, abilities),
        allTicked = visible.all { it.id in state.selection.selectedIds },
        onRow = { actions.run(it, ticked) },
        onAll = { state.selectAll(visible.map { it.id }) },
        onClose = state::clearSelection,
        modifier,
    )
}

@Composable
internal fun SelectionPanel(
    count: Int,
    rows: List<MenuRow>,
    allTicked: Boolean,
    onRow: (MenuRow) -> Unit,
    onAll: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StashistaTheme.colors
    Column(modifier.fillMaxWidth().background(colors.background).padding(horizontal = Spacing.s)) {
        Text(
            pluralStringResource(R.plurals.selection_count, count, count),
            Modifier.padding(horizontal = Spacing.s, vertical = Spacing.xs).semantics { liveRegion = LiveRegionMode.Polite },
            color = colors.text, style = MaterialTheme.typography.titleSmall,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            rows.forEach { row ->
                BarButton(row.barLabel(), row.icon(), { onRow(row) }, danger = row == MenuRow.REMOVE)
            }
            if (!allTicked) BarButton(stringResource(R.string.menu_bar_all), StashistaIcons.Check, onAll, spoken = stringResource(R.string.selection_select_all))
            BarButton(stringResource(R.string.shell_close), StashistaIcons.Close, onClose, spoken = stringResource(R.string.selection_cancel))
        }
    }
}

@Composable
private fun BarButton(label: String, icon: ImageVector, onClick: () -> Unit, danger: Boolean = false, spoken: String? = null) {
    val colors = StashistaTheme.colors
    Column(
        Modifier
            .defaultMinSize(Spacing.touchTarget, Spacing.touchTarget)
            .clip(StashistaTheme.shapes.button)
            .clickable(onClickLabel = spoken, role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.s, vertical = Spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(Sizes.rowIcon), tint = if (danger) colors.error else colors.primary)
        Text(label, color = if (danger) colors.error else colors.text, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun MenuRow.barLabel(): String = stringResource(
    when (this) {
        MenuRow.SHARE -> R.string.action_share
        MenuRow.ADD_FOLDERS -> R.string.menu_bar_tags
        MenuRow.MOVE_FOLDER -> R.string.menu_bar_folder
        MenuRow.COLLECTION -> R.string.menu_bar_collection
        MenuRow.CART_ADD -> R.string.menu_bar_cart
        MenuRow.CART_REMOVE -> R.string.action_remove_cart
        MenuRow.ORDERED -> R.string.action_mark_ordered
        MenuRow.NOT_ORDERED -> R.string.action_remove_orders
        MenuRow.REMOVE_FROM_COLLECTION -> R.string.menu_bar_take_out
        MenuRow.COPY_TO_LIBRARY -> R.string.menu_bar_save
        else -> R.string.menu_remove
    },
)
