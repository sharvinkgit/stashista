package com.stashista.feature.folders

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.Creator
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.SelectionState
import com.stashista.core.ui.EmptyState
import com.stashista.core.ui.LinkAction
import com.stashista.core.ui.LinkActionsSheet
import com.stashista.core.ui.LinkTile
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.SelectionTopBar
import com.stashista.core.ui.failureText
import com.stashista.core.ui.linkActionsFor
import com.stashista.core.ui.selectAll
import com.stashista.core.ui.selectionActionsFor
import com.stashista.core.ui.toggle

/** One creator: photo, numbers, Open profile and every saved post (I09). */
@Composable
fun CreatorPageScreen(services: AppServices, nav: AppNavigator, creatorId: String) {
    val vm: CreatorPageViewModel = viewModel(key = "creator:$creatorId", factory = viewModelFactory { initializer { CreatorPageViewModel(services, creatorId) } })
    val page by vm.page.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf<Pair<LinkAction, Set<Long>>?>(null) }

    fun perform(action: LinkAction, ids: Set<Long>) {
        if (action.needsFolder()) picking = action to ids
        else {
            vm.perform(action, ids)
            if (action == LinkAction.DELETE) vm.stopSelecting()
        }
    }

    CreatorPageContent(
        creatorId, page, selection, vm.abilities, problem,
        onBack = nav::back, onRetry = vm::retry, onProblemShown = vm::problemShown,
        onOpenProfile = vm::openProfile, onShareProfile = vm::shareProfile,
        onStartSelecting = vm::startSelecting, onSelection = vm::setSelection, onStopSelecting = vm::stopSelecting,
        onAction = ::perform, onEditTitle = { link, title -> vm.editTitle(link.id, title) },
    )
    picking?.let { (action, ids) ->
        val multi = action == LinkAction.ADD_TO_FOLDERS
        LinkFolderDialog(multi, folders, mainFolder = null, onDismiss = { picking = null }) { chosen ->
            if (multi) vm.addToFolders(ids, chosen) else vm.move(ids, chosen.first())
            picking = null
            vm.stopSelecting()
        }
    }
}

@Composable
internal fun CreatorPageContent(
    creatorId: String,
    page: CreatorPage,
    selection: SelectionState?,
    abilities: Set<com.stashista.core.model.SourceAbility>,
    problem: com.stashista.core.model.Failure?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onProblemShown: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onShareProfile: (url: String, name: String) -> Unit,
    onStartSelecting: () -> Unit,
    onSelection: (SelectionState) -> Unit,
    onStopSelecting: () -> Unit,
    onAction: (LinkAction, Set<Long>) -> Unit,
    onEditTitle: (LinkItem, String) -> Unit,
) {
    val colors = StashistaTheme.colors
    val creator = (page.creator as? Load.Ready)?.value
    val handle = creator?.handle ?: creatorId.substringAfter(':', creatorId)
    val profileUrl = creator?.profileUrl?.takeIf { it.isNotBlank() }
    val posts = (page.posts as? Load.Ready)?.value
    var menuFor by remember { mutableStateOf<LinkItem?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val problemText = problem?.let(::failureText)
    LaunchedEffect(problemText) {
        if (problemText != null) { snackbar.showSnackbar(problemText); onProblemShown() }
    }
    BackHandler(enabled = selection != null) { onStopSelecting() }
    val bulk = selectionActionsFor(abilities).filter { it != LinkAction.SHARE }
    val creatorLoad = page.creator

    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.fillMaxSize()) {
            if (selection != null) {
                SelectionTopBar(
                    selection, posts?.size ?: 0, if (selection.selectedIds.isEmpty()) emptyList() else bulk,
                    onAction = { onAction(it, selection.selectedIds) },
                    onSelectAll = { onSelection(selection.selectAll(posts.orEmpty().map { it.id })) },
                    onClear = onStopSelecting,
                )
            } else {
                Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onBack, Modifier.size(Spacing.touchTarget)) {
                        Icon(StashistaIcons.Back, stringResource(R.string.folders_back), tint = colors.text)
                    }
                    Text(
                        handle, Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (profileUrl != null) {
                        IconButton({ onShareProfile(profileUrl, creator.shownName()) }, Modifier.size(Spacing.touchTarget)) {
                            Icon(StashistaIcons.Share, stringResource(R.string.creator_share_profile), tint = colors.text)
                        }
                    }
                    if (!posts.isNullOrEmpty() && abilities.isNotEmpty()) {
                        IconButton(onStartSelecting, Modifier.size(Spacing.touchTarget)) {
                            Icon(StashistaIcons.CheckCircle, stringResource(R.string.creator_select), tint = colors.text)
                        }
                    }
                }
            }
            LoadContent(
                if (creatorLoad is Load.Failed) creatorLoad else page.posts, onRetry, stringResource(R.string.creator_error),
                isEmpty = { false }, empty = {}, Modifier.weight(1f),
            ) { list ->
                PostsGrid(handle, creator, profileUrl, list, selection, onOpenProfile, onSelection, onAction) { menuFor = it }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    menuFor?.let { link ->
        LinkActionsSheet(
            link, linkActionsFor(link, abilities),
            onAction = { onAction(it, setOf(link.id)) },
            onEditTitle = { onEditTitle(link, it) },
            onDismiss = { menuFor = null },
        )
    }
}

@Composable
private fun PostsGrid(
    handle: String,
    creator: Creator?,
    profileUrl: String?,
    posts: List<LinkItem>,
    selection: SelectionState?,
    onOpenProfile: (String) -> Unit,
    onSelection: (SelectionState) -> Unit,
    onAction: (LinkAction, Set<Long>) -> Unit,
    onMenu: (LinkItem) -> Unit,
) {
    val colors = StashistaTheme.colors
    val columns = if (LocalDensity.current.fontScale >= 1.3f) 2 else 3
    LazyVerticalGrid(
        GridCells.Fixed(columns), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Spacing.screenEdge, 0.dp, Spacing.screenEdge, Spacing.xxxl),
        horizontalArrangement = Arrangement.spacedBy(Spacing.gridGap),
        verticalArrangement = Arrangement.spacedBy(Spacing.gridGap),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) { Header(handle, creator, profileUrl, posts.size, onOpenProfile) }
        if (posts.isEmpty()) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(stringResource(R.string.creator_empty_title), stringResource(R.string.creator_empty_body, handle), Modifier.padding(top = Spacing.xl))
            }
        } else {
            item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.creator_posts, posts.size), Modifier.padding(top = Spacing.xs).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium, color = colors.text,
                )
            }
            // The ID can be 0 for a link that was never saved: the canonical key keeps keys apart.
            items(posts, key = { keyOf(it.id, it.canonicalKey) }) { link ->
                LinkTile(
                    link,
                    onClick = { if (selection != null) onSelection(selection.toggle(link.id)) else onAction(LinkAction.OPEN, setOf(link.id)) },
                    selected = selection != null && link.id in selection.selectedIds,
                    onLongClick = { if (selection != null) onSelection(selection.toggle(link.id)) else onMenu(link) },
                )
            }
        }
    }
}

@Composable
private fun Header(handle: String, creator: Creator?, profileUrl: String?, saved: Int, onOpenProfile: (String) -> Unit) {
    val colors = StashistaTheme.colors
    val open = stringResource(R.string.creator_open_profile)
    val label = stringResource(if (creator?.platform.equals("YouTube", true)) R.string.creator_subscribers else R.string.creator_followers)
    val followers = creator?.followers?.let { PriceDisplay.short(it.toDouble()) } ?: stringResource(R.string.creator_unknown_count)
    Column(Modifier.fillMaxWidth().padding(vertical = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.l)) {
            val photo = Modifier.clip(CircleShape).let { if (profileUrl != null) it.clickable(onClickLabel = open) { onOpenProfile(profileUrl) } else it }
            CreatorAvatar(creator, 92.dp, photo)
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceEvenly) {
                Stat(saved.toString(), stringResource(R.string.creator_saved))
                Stat(followers, label)
            }
        }
        Column {
            creator?.displayName?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.titleMedium, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val line = creator?.platform?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.creator_handle_platform, handle, it) } ?: "@$handle"
            Text(line, style = MaterialTheme.typography.bodyMedium, color = colors.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (profileUrl != null) {
            Button(
                { onOpenProfile(profileUrl) }, Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.touchTarget),
                shape = StashistaTheme.shapes.button,
            ) { Text(open) }
        }
    }
}

/** A number over its name, spoken as one thing: "12 saved". */
@Composable
private fun Stat(value: String, label: String) {
    val colors = StashistaTheme.colors
    val spoken = stringResource(R.string.creator_stats_description, value, label)
    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = spoken }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = colors.text, maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.text2, textAlign = TextAlign.Center, maxLines = 1)
    }
}
