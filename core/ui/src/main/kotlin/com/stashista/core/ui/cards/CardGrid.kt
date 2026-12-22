package com.stashista.core.ui.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import com.stashista.core.designsystem.Motion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme

/** How many cards fit in [width] (the whole page), from "Items in each row" and the text size. */
@Composable
fun cardColumns(width: Dp): Int {
    val cells = StashistaTheme.grid.tiles(width)
    return with(LocalDensity.current) {
        with(cells) {
            calculateCrossAxisCellSizes((width - Spacing.screenEdge * 2).roundToPx(), Spacing.gridGap.roundToPx()).size
        }
    }
}

/**
 * The card grid inside a LazyColumn, so headings and filters scroll with it. Cards in one row are equally high,
 * which a lazy grid cannot do. [itemKey] must be stable and saveable, for example the link's id.
 */
fun <T> LazyListScope.cardRows(
    items: List<T>,
    columns: Int,
    itemKey: (T) -> Any,
    gap: Dp = Spacing.gridGap,
    content: @Composable (T) -> Unit,
) {
    items(
        count = (items.size + columns - 1) / columns,
        key = { itemKey(items[it * columns]) },
        contentType = { "cardRow" },
    ) { row ->
        Row(
            filterMotion().fillMaxWidth().padding(start = Spacing.screenEdge, end = Spacing.screenEdge, bottom = gap)
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            for (column in 0 until columns) {
                Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) {
                    items.getOrNull(row * columns + column)?.let { key(itemKey(it)) { content(it) } }
                }
            }
        }
    }
}

/** PARITY D27: what stays glides to its new place and what comes or goes fades; instant with reduced motion. */
@Composable
fun LazyItemScope.filterMotion(): Modifier = Modifier.animateItem(
    fadeInSpec = Motion.spec(Motion.FILTER_IN),
    placementSpec = Motion.spec(Motion.FILTER_IN),
    fadeOutSpec = Motion.spec(Motion.FILTER_OUT),
)
