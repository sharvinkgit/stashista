package com.stashista.feature.folders

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import com.stashista.core.model.SourceAbility
import com.stashista.core.ui.FolderAction
import com.stashista.core.ui.FolderBrowser
import com.stashista.core.ui.rememberFolderBrowserState
import com.stashista.core.ui.validateFolderName
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.IconTouch
import com.stashista.core.ui.shell.SheetChoice
import com.stashista.core.ui.shell.TitleBar

private const val MAX_COLLECTIONS = 3

/** The Folders tab: the library's tree. A creator folder (Users, Channels) opens the creator list (I11). */
@Composable
fun FoldersScreen(services: AppServices, nav: AppNavigator) {
    val vm: FoldersViewModel = viewModel(factory = viewModelFactory { initializer { FoldersViewModel(services) } })
    val browser = rememberFolderBrowserState()
    val dialog = rememberFolderDialogState()
    val tree = vm.tree.collectAsStateWithLifecycle().value
    val folders = vm.folders.collectAsStateWithLifecycle().value
    val notice = vm.notice.collectAsStateWithLifecycle().value
    val problem = vm.problem.collectAsStateWithLifecycle().value
    val organize = vm.organize.collectAsStateWithLifecycle().value
    val question = vm.question.collectAsStateWithLifecycle().value
    val collections = vm.collections.collectAsStateWithLifecycle().value
    var menu by rememberSaveable { mutableStateOf(false) }
    val colors = StashistaTheme.colors
    OrganizeResultEffect(organize, vm::organizeFinished)

    Box(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.fillMaxSize()) {
            TitleBar(stringResource(R.string.folders_title), nav::back) {
                if (SourceAbility.ORGANIZE in vm.abilities) {
                    IconTouch(StashistaIcons.Tidy, stringResource(R.string.folders_tidy), { vm.organize(null) })
                }
                if (SourceAbility.EDIT_FOLDERS in vm.abilities) {
                    IconTouch(StashistaIcons.Add, stringResource(R.string.folders_new), { dialog.open(FolderAction.NEW_SUBFOLDER, "") })
                }
                IconTouch(StashistaIcons.More, stringResource(R.string.folders_more), { menu = true })
            }
            if (organize.running) {
                Text(
                    stringResource(R.string.folders_sorting, organize.done, organize.total),
                    Modifier.padding(horizontal = Spacing.screenEdge).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall, color = colors.text2,
                )
            }
            FolderBrowser(
                vm.source,
                onOpen = { path ->
                    val platform = tree?.nodes?.firstOrNull { it.path.equals(path, true) }?.creatorPlatform
                    if (platform != null) nav.openCreators(platform) else nav.openFolders(FolderSourceRef.Library, path)
                },
                onAction = { action, path -> dialog.open(action, path) },
                onNewFolder = { typed ->
                    // "Create “name”" from the search box makes it at once; anything else asks for a name.
                    val top = siblingNames(tree, null)
                    if (typed.isNotBlank() && validateFolderName(typed, top) == null) vm.create(null, typed.trim())
                    else dialog.open(FolderAction.NEW_SUBFOLDER, "")
                },
                modifier = Modifier.weight(1f),
                state = browser,
            )
        }
        NoticeHost(notice, problem, vm::noticeShown, vm::problemShown, Modifier.align(Alignment.BottomCenter))
    }

    if (menu) {
        AppSheet(stringResource(R.string.folders_more), { menu = false }) {
            @Composable
            fun entry(label: Int, icon: ImageVector, go: () -> Unit) =
                SheetChoice(stringResource(label), { menu = false; go() }, icon = icon)
            entry(R.string.folders_share_all, StashistaIcons.Share) { nav.openShare(FolderSourceRef.Library) }
            if (collections < MAX_COLLECTIONS) entry(R.string.folders_new_collection, StashistaIcons.Add) { nav.editProfile(null) }
            if (collections > 0) entry(R.string.folders_my_collections, StashistaIcons.List) { nav.openProfiles(false) }
            entry(R.string.folders_received_collections, StashistaIcons.Download) { nav.openProfiles(true) }
        }
    }
    question?.let { SortQuestionSheet(it, vm::confirm, vm::cancelQuestion) }
    dialog.kind?.let { kind ->
        FolderActionDialog(
            kind, dialog.path, tree, folders, vm::impact,
            onCreate = { parent, name -> vm.create(parent, name) },
            // D23: the folders the user had open follow a rename, a move or a delete.
            onRename = { path, name -> vm.rename(path, name) { to -> if (to != null) browser.followed(path, to) } },
            onMove = { path, parent -> vm.move(path, parent) { to -> if (to != null) browser.followed(path, to) } },
            onDelete = { path, mode -> vm.delete(path, mode) { ok -> if (ok) browser.followed(path, null) } },
            onDismiss = dialog::close,
        )
    }
}
