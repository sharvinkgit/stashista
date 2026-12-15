package com.stashista.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.tabular
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkSort

/**
 * Links that are waiting to be copied somewhere (an opened file, later a received profile): each row has a tick, a
 * subfolder filter and a sort, and the list changes with the same filter motion as a folder page (D27). Tap ticks or
 * unticks, long-press asks the screen to look at the link ([onLook]). [chosen] holds link IDs; nothing is ticked on its
 * own, so the caller decides the start (all of them, usually).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StagedList(
    links: List<LinkItem>,
    chosen: Set<Long>,
    onChosen: (Set<Long>) -> Unit,
    modifier: Modifier = Modifier,
    root: String? = null,
    onLook: (LinkItem) -> Unit = {},
) {
    val colors = StashistaTheme.colors
    var sort by rememberSaveable { mutableStateOf(LinkSort.NEWEST) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val options = remember(root, links) { subfolderOptions(root, links) }
    // A subfolder that left the list counts as "all"; read-only here, no state write during composition.
    val subfolder = picked?.takeIf { p -> options.any { it.path.equals(p, true) } }
    val ids = remember(links) { links.mapTo(HashSet()) { it.id } }
    val ticked = chosen.count { it in ids }
    Column(modifier.fillMaxWidth()) {
        Text(
            "$ticked of ${links.size} selected",
            Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.xs).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleSmall.tabular(), color = colors.text,
        )
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.screenEdge),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            SubfolderButton(options, subfolder, links.size, { picked = it })
            SortButton(sort, { sort = it }, options = FolderSorts)
            val visible = filterBySubfolder(links, subfolder).map { it.id }.toSet()
            val all = visible.all { it in chosen }
            TextButton(
                { onChosen(if (all) chosen - visible else chosen + visible) },
                Modifier.defaultMinSize(minHeight = Spacing.touchTarget),
                enabled = visible.isNotEmpty(),
            ) { Text(if (all) "Select none" else "Select all") }
        }
        FilteredContent(subfolder to sort, Modifier.weight(1f, fill = true)) { (sub, order) ->
            val shown = sortLinks(filterBySubfolder(links, sub), order)
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(Spacing.screenEdge)) {
                items(shown, key = { it.id }) { link ->
                    LinkRow(
                        link, { onChosen(if (link.id in chosen) chosen - link.id else chosen + link.id) },
                        selected = link.id in chosen, onLongClick = { onLook(link) },
                    )
                }
            }
        }
    }
}
