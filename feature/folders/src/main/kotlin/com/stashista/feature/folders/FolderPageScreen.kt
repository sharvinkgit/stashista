package com.stashista.feature.folders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.MainTab
import com.stashista.core.ui.FolderAction
import com.stashista.core.ui.FolderPage
import com.stashista.core.ui.FolderPageAction
import com.stashista.core.ui.FolderPageActions
import com.stashista.core.ui.FolderPageMenu
import com.stashista.core.ui.LinkAction
import com.stashista.core.ui.rememberFolderPageState

/**
 * One library folder with everything below it. [initialPath] comes from the route. A rename of this folder moves the
 * screen to the new path before the old one disappears from the tree, so the page does not think it was deleted.
 */
@Composable
fun FolderPageScreen(services: AppServices, nav: AppNavigator, initialPath: String) {
    val vm: FoldersViewModel = viewModel(factory = viewModelFactory { initializer { FoldersViewModel(services) } })
    val dialog = rememberFolderDialogState()
    val tree by vm.tree.collectAsStateWithLifecycle()
    val folders by vm.folders.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    val colors = StashistaTheme.colors
    val organize by vm.organize.collectAsStateWithLifecycle()
    OrganizeResultEffect(organize, vm::organizeFinished)

    var path by rememberSaveable(initialPath) { mutableStateOf(initialPath) }
    val usersPlatform = tree?.nodes?.firstOrNull { it.creatorPlatform != null && it.creatorCount > 0 && it.path.parentOf().equals(path, true) }?.creatorPlatform
    val images by remember(usersPlatform) { usersPlatform?.let(vm::creatorImages) ?: kotlinx.coroutines.flow.flowOf(emptyList()) }.collectAsStateWithLifecycle(emptyList())
    // True from the moment a rename or delete is sent until its answer: the tree may change before the answer arrives.
    var settling by remember { mutableStateOf(false) }
    var left by remember { mutableStateOf(false) }
    fun leave() {
        if (!left) { left = true; nav.back() }
    }
    var picking by remember { mutableStateOf<Pair<LinkAction, Set<Long>>?>(null) }

    fun perform(action: LinkAction, ids: Set<Long>) {
        if (action.needsFolder()) picking = action to ids else vm.perform(action, ids, tag = path)
    }

    val actions = FolderPageActions(
        onLinkAction = { action, link -> perform(action, setOf(link.id)) },
        onEditTitle = { link, title -> vm.editTitle(link.id, title) },
        onSelectionAction = { action, ids -> perform(action, ids) },
        onOpenFolder = { to -> if (to == null) nav.openTab(MainTab.FOLDERS) else nav.openFolders(FolderSourceRef.Library, to) },
        onOpenCreators = nav::openCreators,
    )

    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = Spacing.xs, end = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                IconButton(::leave, Modifier.size(Spacing.touchTarget)) {
                    Icon(StashistaIcons.Back, stringResource(R.string.folders_back), tint = colors.text)
                }
                Text(
                    path.nameOf(), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                FolderPageMenu(vm.abilities, { action ->
                    when (action) {
                        FolderPageAction.ORGANIZE -> vm.organize(path)
                        FolderPageAction.SEND_TO_AI -> vm.sendFolderToAi(path)
                        FolderPageAction.NEW_SUBFOLDER -> dialog.open(FolderAction.NEW_SUBFOLDER, path)
                        FolderPageAction.RENAME -> dialog.open(FolderAction.RENAME, path)
                        FolderPageAction.DELETE -> dialog.open(FolderAction.DELETE, path)
                    }
                })
            }
            FolderPage(
                vm.source, path, actions, Modifier.weight(1f),
                // Keyed on the route's path, so a rename keeps the sort and filter the user chose.
                state = rememberFolderPageState(initialPath),
                onGone = { if (!settling) leave() },
                creatorImages = images,
            )
        }
        NoticeHost(notice, problem, vm::noticeShown, vm::problemShown, Modifier.align(Alignment.BottomCenter))
    }

    dialog.kind?.let { kind ->
        FolderActionDialog(
            kind, dialog.path, tree, folders, vm::impact,
            onCreate = { parent, name -> vm.create(parent, name) },
            onRename = { from, name ->
                settling = true
                vm.rename(from, name) { to ->
                    if (to != null) path = followRename(path, from, to)
                    settling = false
                }
            },
            onMove = { _, _ -> },
            onDelete = { from, mode ->
                settling = true
                vm.delete(from, mode) { ok ->
                    settling = false
                    if (ok && from.equals(path, true)) leave()
                }
            },
            onDismiss = dialog::close,
        )
    }
    picking?.let { (action, ids) ->
        val multi = action == LinkAction.ADD_TO_FOLDERS
        LinkFolderDialog(multi, folders, mainFolder = null, onDismiss = { picking = null }) { chosen ->
            if (multi) vm.addToFolders(ids, chosen) else vm.move(ids, chosen.first())
            picking = null
        }
    }
}
