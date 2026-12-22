// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.feature.folders

import com.stashista.core.ui.shownTag
import com.stashista.core.ui.shownFolderName
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.stashista.core.model.FolderNode
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkSort
import com.stashista.core.model.Load
import com.stashista.core.model.MainTab
import com.stashista.core.model.Measure
import com.stashista.core.model.PriceText
import com.stashista.core.model.StepRange
import com.stashista.core.model.allFolderPaths
import com.stashista.core.model.shelf.TagNames
import com.stashista.core.ui.Breadcrumb
import com.stashista.core.ui.FolderAction
import com.stashista.core.ui.FolderPageAction
import com.stashista.core.ui.FolderSorts
import com.stashista.core.ui.LinkImage
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.RangeKind
import com.stashista.core.ui.SubfolderOption
import com.stashista.core.ui.active
import com.stashista.core.ui.asLoad
import com.stashista.core.ui.cards.MediaCard
import com.stashista.core.ui.cards.OtherRow
import com.stashista.core.ui.cards.cardColumns
import com.stashista.core.ui.cards.cardRows
import com.stashista.core.ui.cards.filterMotion
import com.stashista.core.ui.filter.RangeSheetContent
import com.stashista.core.ui.filterBySubfolder
import com.stashista.core.ui.folderPageActionsFor
import com.stashista.core.ui.menu.ItemMenuHost
import com.stashista.core.ui.menu.ItemMenuState
import com.stashista.core.ui.menu.ItemSelectionBar
import com.stashista.core.ui.menu.rememberItemMenuState
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.ChipRow
import com.stashista.core.ui.shell.FilterChip
import com.stashista.core.ui.shell.HeadingRow
import com.stashista.core.ui.shell.IconTouch
import com.stashista.core.ui.shell.PlainSheet
import com.stashista.core.ui.shell.RowBox
import com.stashista.core.ui.shell.SheetChoice
import com.stashista.core.ui.shell.StateMessage
import com.stashista.core.ui.shell.TitleBar
import com.stashista.core.ui.shell.ToastHost
import com.stashista.core.ui.sortLinks
import com.stashista.core.ui.subfolderOptions

private enum class PageSheet { MENU, SUBFOLDERS, PRICE }

/**
 * One library folder with everything below it. [initialPath] comes from the route. A rename of this folder moves the
 * screen to the new path before the old one disappears from the tree, so the page does not think it was deleted.
 */
@Composable
fun FolderPageScreen(services: AppServices, nav: AppNavigator, initialPath: String) {
    val vm: FoldersViewModel = viewModel(factory = viewModelFactory { initializer { FoldersViewModel(services) } })
    val dialog = rememberFolderDialogState()
    val menu = rememberItemMenuState()
    val tree = vm.tree.collectAsStateWithLifecycle().value
    val folders = vm.folders.collectAsStateWithLifecycle().value
    val notice = vm.notice.collectAsStateWithLifecycle().value
    val problem = vm.problem.collectAsStateWithLifecycle().value
    val question = vm.question.collectAsStateWithLifecycle().value
    val organize = vm.organize.collectAsStateWithLifecycle().value
    val colors = StashistaTheme.colors
    OrganizeResultEffect(organize, vm::organizeFinished)

    var path by rememberSaveable(initialPath) { mutableStateOf(initialPath) }
    // Keyed on the route's path, so a rename keeps the sort and filter the user chose.
    var sort by rememberSaveable(initialPath) { mutableStateOf(LinkSort.NEWEST) }
    var subfolder by rememberSaveable(initialPath) { mutableStateOf<String?>(null) }
    var tag by rememberSaveable(initialPath) { mutableStateOf<String?>(null) }
    var currency by rememberSaveable(initialPath) { mutableStateOf<String?>(null) }
    var range by remember(initialPath) { mutableStateOf<StepRange?>(null) }
    var sheet by rememberSaveable { mutableStateOf<PageSheet?>(null) }

    // True from the moment a rename or delete is sent until its answer: the tree may change before the answer arrives.
    var settling by remember { mutableStateOf(false) }
    var left by remember { mutableStateOf(false) }
    fun leave() {
        if (!left) { left = true; nav.back() }
    }

    var attempt by remember { mutableIntStateOf(0) }
    val load = remember(path, attempt) { vm.source.observeLinks(path).asLoad() }.collectAsStateWithLifecycle(Load.Loading).value
    LaunchedEffect(Unit) { vm.source.observeInfo().collect { if (it == null) leave() } }
    LaunchedEffect(tree) { tree?.let { if (!settling && it.nodes.none { n -> n.path.equals(path, true) }) leave() } }

    val links = (load as? Load.Ready)?.value.orEmpty()
    val subfolders = remember(path, links) { subfolderOptions(path, links) }
    // D26: a subfolder that has gone falls back to All.
    val sub = subfolder?.takeIf { s -> subfolders.any { it.path.equals(s, true) } }
    val inView = remember(links, sub, tag, sort) {
        sortLinks(filterBySubfolder(links, sub), sort).filter { l -> tag == null || TagNames.of(l).any { it.equals(tag, true) } }
    }
    val priced = remember(inView) { inView.filter { it.category == LinkCategory.PRODUCT && PriceText.amountOf(it.price) != null } }
    val currencies = remember(priced) { StepRange.currencies(priced.map { PriceText.currencyOf(it.price) }) }
    val money = currency?.takeIf { it in currencies } ?: currencies.firstOrNull()
    val full = remember(priced, money) {
        StepRange.of(priced.filter { PriceText.currencyOf(it.price) == money }.maxOfOrNull { PriceText.amountOf(it.price) ?: 0.0 } ?: 0.0)
    }
    val prices = full?.let { range?.withStops(it.stops) ?: it }
    val (products, others) = remember(inView, prices, money) {
        val (p, o) = inView.partition { it.category == LinkCategory.PRODUCT }
        StepRange.filter(p, prices, money) { l ->
            PriceText.amountOf(l.price)?.let { Measure(it, it, PriceText.currencyOf(l.price)) }
        }.items to o
    }
    val shown = products + others
    val filtered = sub != null || tag != null || prices?.isFull == false
    fun showAll() { subfolder = null; tag = null; range = null }

    val users = tree?.nodes?.firstOrNull { it.creatorPlatform != null && it.creatorCount > 0 && it.path.parentOf().equals(path, true) }
    val images = remember(users?.creatorPlatform) { users?.creatorPlatform?.let(vm::creatorImages) ?: kotlinx.coroutines.flow.flowOf(emptyList()) }
        .collectAsStateWithLifecycle(emptyList()).value

    BackHandler(menu.selection.active) { menu.clearSelection() }

    Box(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.fillMaxSize()) {
            if (menu.selection.active) ItemSelectionBar(menu, shown)
            else TitleBar(shownFolderName(path), ::leave) {
                if (folderPageActionsFor(vm.abilities).isNotEmpty()) {
                    IconTouch(StashistaIcons.More, stringResource(R.string.folders_menu), { sheet = PageSheet.MENU })
                }
            }
            Breadcrumb(path, { to -> if (to == null) nav.openTab(MainTab.FOLDERS) else nav.openFolders(FolderSourceRef.Library, to) })
            if (load !is Load.Ready) {
                LoadContent(load, { attempt++ }, stringResource(R.string.folder_error), { false }, {}, Modifier.weight(1f)) {}
            } else BoxWithConstraints(Modifier.weight(1f)) {
                val columns = cardColumns(maxWidth)
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xxxl)) {
                    item(key = "chips") {
                        ChipRow {
                            if (subfolders.isNotEmpty()) {
                                val name = sub?.let { shownFolderName(it) } ?: stringResource(R.string.folder_all)
                                FilterChip(
                                    name, { sheet = PageSheet.SUBFOLDERS }, icon = StashistaIcons.Folder,
                                    trailing = StashistaIcons.ChevronDown, spoken = stringResource(R.string.folder_subfolder, name),
                                )
                            }
                            FilterChip(
                                stringResource(sortLabel(sort)),
                                { sort = FolderSorts[(FolderSorts.indexOf(sort) + 1) % FolderSorts.size] },
                                icon = StashistaIcons.Sort,
                            )
                            if (prices != null) {
                                FilterChip(
                                    stringResource(R.string.folder_price), { sheet = PageSheet.PRICE },
                                    selected = if (prices.isFull) null else true, icon = StashistaIcons.Filter,
                                )
                            }
                            tag?.let {
                                FilterChip(
                                    shownTag(it), { tag = null }, selected = true, trailing = StashistaIcons.Close,
                                    spoken = stringResource(R.string.folder_remove_tag, shownTag(it)),
                                )
                            }
                            sub?.let {
                                FilterChip(stringResource(R.string.folder_open, shownFolderName(it)), { nav.openFolders(FolderSourceRef.Library, it) })
                            }
                        }
                    }
                    if (filtered) {
                        item(key = "count") {
                            HeadingRow(stringResource(R.string.folder_shown, shown.size, links.size), onClear = ::showAll)
                        }
                    }
                    if (users != null) {
                        item(key = "users") { UsersRow(users, images) { nav.openCreators(users.creatorPlatform.orEmpty()) } }
                    }
                    if (shown.isEmpty()) {
                        item(key = "empty") {
                            if (links.isEmpty()) {
                                StateMessage(stringResource(R.string.folder_empty_title), stringResource(R.string.folder_empty_body))
                            } else {
                                StateMessage(
                                    stringResource(R.string.folder_no_match_title), stringResource(R.string.folder_no_match_body),
                                    actionLabel = stringResource(R.string.folder_show_all), onAction = ::showAll,
                                )
                            }
                        }
                    }
                    if (products.isNotEmpty()) {
                        item(key = "products") { HeadingRow(stringResource(R.string.folder_products, products.size)) }
                        cards(products, columns, path, menu, vm) { tag = it }
                    }
                    if (others.isNotEmpty()) {
                        item(key = "links") { HeadingRow(stringResource(R.string.folder_links, others.size)) }
                        val (videos, rows) = others.partition { it.category == LinkCategory.SOCIAL }
                        cards(videos, columns, path, menu, vm) { tag = it }
                        items(rows, key = { it.id }) { link ->
                            OtherRow(
                                link, TagNames.of(link),
                                onOpen = { if (menu.selection.active) menu.select(link.id) else vm.open(link) },
                                onOptions = { menu.open(link, tagFolder(link, path)) },
                                onFavourite = { vm.favourite(link) },
                                onTag = { tag = it },
                                modifier = filterMotion().padding(start = Spacing.screenEdge, end = Spacing.screenEdge, bottom = Spacing.gridGap),
                                selected = link.id in menu.selection.selectedIds,
                            )
                        }
                    }
                }
            }
        }
        NoticeHost(notice, problem, vm::noticeShown, vm::problemShown, Modifier.align(Alignment.BottomCenter))
        ToastHost(menu.toast, menu::toastDone, Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.s))
    }
    ItemMenuHost(menu, onEdit = nav::editItem, onViewCart = nav::openCart, onCreateCollection = { nav.editProfile() })

    when (sheet) {
        null -> Unit
        PageSheet.MENU -> AppSheet(shownFolderName(path), { sheet = null }) {
            folderPageActionsFor(vm.abilities).forEach { action ->
                SheetChoice(stringResource(menuLabel(action)), {
                    sheet = null
                    when (action) {
                        FolderPageAction.ORGANIZE -> vm.organize(path)
                        FolderPageAction.SEND_TO_AI -> vm.sendFolderToAi(path)
                        FolderPageAction.NEW_SUBFOLDER -> dialog.open(FolderAction.NEW_SUBFOLDER, path)
                        FolderPageAction.RENAME -> dialog.open(FolderAction.RENAME, path)
                        FolderPageAction.DELETE -> dialog.open(FolderAction.DELETE, path)
                    }
                }, danger = action == FolderPageAction.DELETE)
            }
        }
        PageSheet.SUBFOLDERS -> AppSheet(stringResource(R.string.folder_subfolder_title), { sheet = null }) {
            SubfolderChoices(subfolders, sub, links.size) { subfolder = it; sheet = null }
        }
        PageSheet.PRICE -> if (prices != null) {
            PlainSheet({ sheet = null }) {
                RangeSheetContent(
                    prices, RangeKind.PRICE, { range = it }, { range = null }, { sheet = null },
                    currency = money, currencies = currencies, onCurrency = { currency = it; range = null },
                )
            }
        }
    }
    question?.let { SortQuestionSheet(it, vm::confirm, vm::cancelQuestion) }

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
}

/** The folder a link is listed under when that is only a tag, else null. Decides "Remove from folder". */
private fun tagFolder(link: LinkItem, path: String): String? =
    path.takeUnless { link.folderPath.equals(path, true) || link.folderPath.startsWith("$path/", ignoreCase = true) }
        ?.takeIf { p -> link.allFolderPaths.any { it.equals(p, true) } }

private fun LazyListScope.cards(
    links: List<LinkItem>, columns: Int, path: String, menu: ItemMenuState, vm: FoldersViewModel, onTag: (String) -> Unit,
) = cardRows(links, columns, { it.id }) { link ->
    MediaCard(
        link, TagNames.of(link),
        onOpen = { if (menu.selection.active) menu.select(link.id) else vm.open(link) },
        onOptions = { menu.open(link, tagFolder(link, path)) },
        onFavourite = { vm.favourite(link) },
        onTag = onTag,
        selected = link.id in menu.selection.selectedIds,
    )
}

@Composable
private fun SubfolderChoices(options: List<SubfolderOption>, selected: String?, total: Int, onSelect: (String?) -> Unit) {
    SheetChoice(
        stringResource(R.string.folder_choice, stringResource(R.string.folder_all), total), { onSelect(null) },
        selected = selected == null,
    )
    options.forEach {
        SheetChoice(stringResource(R.string.folder_choice, shownFolderName(it.path, it.name), it.count), { onSelect(it.path) }, selected = it.path.equals(selected, true))
    }
}

/** D31: "Users" or "Channels" with the creator count and up to three photos. */
@Composable
private fun UsersRow(node: FolderNode, images: List<String?>, onClick: () -> Unit) {
    val colors = StashistaTheme.colors
    val name = shownFolderName(node.path)
    val count = pluralStringResource(R.plurals.folder_creators, node.creatorCount, node.creatorCount)
    RowBox(Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.s)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) { contentDescription = "$name, $count" }
                .heightIn(min = 64.dp).padding(Spacing.m),
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (images.isEmpty()) Icon(StashistaIcons.People, null, Modifier.size(Spacing.icon), tint = colors.primary)
            else Row(horizontalArrangement = Arrangement.spacedBy((-12).dp)) {
                images.forEach {
                    LinkImage(it, node.creatorPlatform.orEmpty(), Modifier.size(32.dp).clip(CircleShape).border(2.dp, colors.surface, CircleShape))
                }
            }
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, color = colors.text)
                Text(count, style = MaterialTheme.typography.bodySmall, color = colors.text2)
            }
            Icon(StashistaIcons.ChevronRight, null, tint = colors.text2)
        }
    }
}

private fun sortLabel(sort: LinkSort): Int = when (sort) {
    LinkSort.OLDEST -> R.string.folder_sort_oldest
    LinkSort.TITLE -> R.string.folder_sort_title
    else -> R.string.folder_sort_newest
}

private fun menuLabel(action: FolderPageAction): Int = when (action) {
    FolderPageAction.ORGANIZE -> R.string.folders_menu_organize
    FolderPageAction.SEND_TO_AI -> R.string.folders_menu_send
    FolderPageAction.NEW_SUBFOLDER -> R.string.folders_menu_new
    FolderPageAction.RENAME -> R.string.folders_menu_rename
    FolderPageAction.DELETE -> R.string.folders_menu_delete
}
