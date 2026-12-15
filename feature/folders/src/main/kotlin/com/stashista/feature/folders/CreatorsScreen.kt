package com.stashista.feature.folders

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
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
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.CreatorRow
import com.stashista.core.model.CreatorSort
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.StepRange
import com.stashista.core.ui.EmptyState
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.RangeKind
import com.stashista.core.ui.SearchField
import com.stashista.core.ui.StepRangePanel
import com.stashista.core.ui.rememberStepRangeState

/** The creators of one platform: Instagram users, YouTube channels, and so on. */
@Composable
fun CreatorsScreen(services: AppServices, nav: AppNavigator, platform: String) {
    val vm: CreatorsViewModel = viewModel(key = "creators:$platform", factory = viewModelFactory { initializer { CreatorsViewModel(services, platform, createSavedStateHandle()) } })
    val view by vm.view.collectAsStateWithLifecycle()
    val typed by vm.query.collectAsStateWithLifecycle()
    CreatorsContent(
        view, typed, onBack = nav::back, onOpen = nav::openCreator,
        onQuery = vm::setQuery, onSort = vm::setSort, onRange = vm::setRange, onRetry = vm::retry,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CreatorsContent(
    view: CreatorsView,
    typed: String,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onQuery: (String) -> Unit,
    onSort: (CreatorSort) -> Unit,
    onRange: (StepRange?) -> Unit,
    onRetry: () -> Unit,
) {
    val colors = StashistaTheme.colors
    val state = view.state
    var panel by rememberSaveable { mutableStateOf(false) }
    val scale = state.followers?.scale
    val title = stringResource(
        if (state.platform.equals("YouTube", true)) R.string.creators_title_channels else R.string.creators_title_users, state.platform,
    )
    // The slider only makes sense while somebody has a known count; drop an open panel when that stops.
    LaunchedEffect(scale == null) { if (scale == null) panel = false }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.size(Spacing.touchTarget)) {
                Icon(StashistaIcons.Back, stringResource(R.string.folders_back), tint = colors.text)
            }
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (view.total > 0) {
                    Text(pluralStringResource(R.plurals.creators_count, view.total, view.total), style = MaterialTheme.typography.bodySmall, color = colors.text2)
                }
            }
        }
        if (view.total > 0 || typed.isNotEmpty()) {
            SearchField(typed, onQuery, stringResource(R.string.creators_search), Modifier.padding(horizontal = Spacing.screenEdge))
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.screenEdge, vertical = Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                CreatorSortButton(state.sort, onSort)
                if (scale != null) {
                    TextButton({ panel = !panel }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                        Icon(StashistaIcons.Filter, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.creators_followers_button), Modifier.padding(start = Spacing.xs))
                    }
                }
            }
            if (panel && scale != null) {
                FollowersPanel(scale, onRange, { panel = false }, Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.xs))
            }
        }
        LoadContent(state.rows, onRetry, stringResource(R.string.creators_error), isEmpty = { false }, empty = {}, Modifier.weight(1f)) { rows ->
            if (rows.isEmpty()) {
                when {
                    view.total == 0 -> EmptyState(stringResource(R.string.creators_empty_title), stringResource(R.string.creators_empty_body))
                    state.query.isNotBlank() -> EmptyState(
                        stringResource(R.string.creators_no_match_title), stringResource(R.string.creators_no_match_body, state.query.trim()),
                        actionLabel = stringResource(R.string.creators_clear_search), onAction = { onQuery("") },
                    )
                    else -> EmptyState(
                        stringResource(R.string.creators_range_title), stringResource(R.string.creators_range_body),
                        actionLabel = stringResource(R.string.creators_range_reset), onAction = { onRange(null); panel = false },
                    )
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Spacing.screenEdge, Spacing.xs, Spacing.screenEdge, Spacing.xxxl)) {
                    items(rows, key = { it.creator.id }) { row -> CreatorRowItem(row) { onOpen(row.creator.id) } }
                }
            }
        }
    }
}

@Composable
private fun FollowersPanel(scale: StepRange, onRange: (StepRange?) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val range = rememberStepRangeState(scale.stops) { onRange(it) }
    // Closing and opening the panel again keeps what was chosen: start where the list is now.
    LaunchedEffect(Unit) { range.range = scale }
    StepRangePanel(range.range, RangeKind.FOLLOWERS, { range.range = it }, range::reset, onDone, modifier)
}

@Composable
private fun CreatorSortButton(sort: CreatorSort, onSort: (CreatorSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = sort.label()
    val described = stringResource(R.string.creators_sort_description, label)
    Box {
        FilledTonalButton(
            { open = true },
            Modifier.defaultMinSize(minHeight = Spacing.touchTarget).semantics { contentDescription = described },
            shape = StashistaTheme.shapes.button,
        ) {
            Icon(StashistaIcons.Sort, null, Modifier.size(18.dp))
            Text(label, Modifier.padding(start = Spacing.xs), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(open, { open = false }, shape = StashistaTheme.shapes.menu) {
            CreatorSort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label(), color = if (option == sort) StashistaTheme.colors.primary else StashistaTheme.colors.text) },
                    onClick = { open = false; onSort(option) },
                    modifier = Modifier.defaultMinSize(minHeight = Spacing.touchTarget),
                )
            }
        }
    }
}

@Composable
private fun CreatorSort.label() = stringResource(
    when (this) {
        CreatorSort.FOLLOWERS -> R.string.creators_sort_followers
        CreatorSort.SAVED -> R.string.creators_sort_saved
        CreatorSort.NAME -> R.string.creators_sort_name
    },
)

/** Ringed photo, handle, name, followers and saved count (I06). The whole row is one 72 dp button. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CreatorRowItem(row: CreatorRow, onClick: () -> Unit) {
    val colors = StashistaTheme.colors
    val creator = row.creator
    val counts = creator.followers?.let { stringResource(R.string.creators_followers_saved, PriceDisplay.short(it.toDouble()), row.saved) }
        ?: stringResource(R.string.creators_saved_only, row.saved)
    val spoken = listOfNotNull(creator.handle, creator.extraName(), counts).joinToString(", ")
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 72.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(vertical = Spacing.s),
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CreatorAvatar(creator, 56.dp)
        Column(Modifier.weight(1f)) {
            Text(creator.handle, style = MaterialTheme.typography.titleSmall, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            creator.extraName()?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(counts, style = MaterialTheme.typography.bodySmall, color = colors.text2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(StashistaIcons.ChevronRight, null, tint = colors.text2)
    }
}
