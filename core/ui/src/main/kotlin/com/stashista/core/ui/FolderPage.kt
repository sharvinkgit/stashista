package com.stashista.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.tabular
import com.stashista.core.model.FolderNode
import com.stashista.core.model.FolderSource
import com.stashista.core.model.FolderTree
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkSort
import com.stashista.core.model.Load
import com.stashista.core.model.Measure
import com.stashista.core.model.PriceText
import com.stashista.core.model.SelectionState
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.StepRange

/** What the folder page remembers: sort, subfolder filter, price range, selection. Survives rotation (not the price range). */
@Stable
class FolderPageState(
    sort: LinkSort = LinkSort.NEWEST,
    subfolder: String? = null,
    selecting: Boolean = false,
    selection: SelectionState = SelectionState(),
) {
    var sort by mutableStateOf(sort)
    var subfolder by mutableStateOf(subfolder)
    var selecting by mutableStateOf(selecting)
    var selection by mutableStateOf(selection)
    var range by mutableStateOf<StepRange?>(null)
    var currency by mutableStateOf<String?>(null)
    var priceOpen by mutableStateOf(false)

    fun clearSelection() { selecting = false; selection = SelectionState() }

    companion object {
        val Saver = listSaver<FolderPageState, Any>(
            save = { listOf(it.sort.name, it.subfolder.orEmpty(), it.selecting, it.selection.selectedIds.toList()) },
            restore = {
                @Suppress("UNCHECKED_CAST")
                FolderPageState(LinkSort.valueOf(it[0] as String), (it[1] as String).ifEmpty { null }, it[2] as Boolean, SelectionState((it[3] as List<Long>).toSet()))
            },
        )
    }
}

/** A new page state for each folder: the filter of one folder is not the filter of the next. */
@Composable
fun rememberFolderPageState(path: String): FolderPageState = rememberSaveable(path, saver = FolderPageState.Saver) { FolderPageState() }

/** What the page asks its screen to do. The screen owns navigation, dialogs and the repositories. */
class FolderPageActions(
    val onLinkAction: (LinkAction, LinkItem) -> Unit,
    val onEditTitle: (LinkItem, String) -> Unit = { _, _ -> },
    val onSelectionAction: (LinkAction, Set<Long>) -> Unit = { _, _ -> },
    /** Breadcrumb: a folder path, or null for the Folders list. */
    val onOpenFolder: (String?) -> Unit = {},
    val onOpenCreators: (platform: String) -> Unit = {},
)

/**
 * The page of one folder from any [FolderSource]: the links in it and in every folder below, products as cards under
 * "Products", the rest as tiles under "Links". [onGone] runs when the source or the folder no longer exists.
 */
@Composable
fun FolderPage(
    source: FolderSource,
    path: String,
    actions: FolderPageActions,
    modifier: Modifier = Modifier,
    state: FolderPageState = rememberFolderPageState(path),
    onGone: () -> Unit = {},
    /** D31: photos for the "Users" card, first three are drawn. The screen has the creators; empty = a people icon. */
    creatorImages: List<String?> = emptyList(),
) {
    var attempt by remember { mutableIntStateOf(0) }
    val links by remember(source, path, attempt) { source.observeLinks(path).asLoad() }.collectAsState(Load.Loading)
    val tree by remember(source, attempt) { source.observeTree() }.collectAsState(null)
    LaunchedEffect(source) { source.observeInfo().collect { if (it == null) onGone() } }
    LaunchedEffect(tree) { tree?.let { if (it.nodes.none { n -> n.path.equals(path, true) }) onGone() } }
    Column(modifier.fillMaxWidth()) {
        Breadcrumb(path, actions.onOpenFolder)
        LoadContent(
            links, { attempt++ }, "This folder could not be opened.", isEmpty = { false }, empty = {},
            Modifier.weight(1f, fill = true),
        ) { all ->
            FolderPageContent(path, all, tree?.usersFolderOf(path), source.abilities, state, actions, creatorImages = creatorImages)
        }
    }
}

/** The "Users" or "Channels" folder directly below [path], when it has creators (D31). */
internal fun FolderTree.usersFolderOf(path: String): FolderNode? =
    nodes.firstOrNull { it.creatorPlatform != null && it.creatorCount > 0 && it.path.parentFolder().equals(path, true) }

private val Fraction6 = GridCells.Fixed(6)

/** Stateless page body. [users] is the creator folder card; [links] is the whole subtree, unfiltered. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FolderPageContent(
    path: String,
    links: List<LinkItem>,
    users: FolderNode?,
    abilities: Set<SourceAbility>,
    state: FolderPageState,
    actions: FolderPageActions,
    modifier: Modifier = Modifier,
    creatorImages: List<String?> = emptyList(),
) {
    val colors = StashistaTheme.colors
    val subfolders = remember(path, links) { subfolderOptions(path, links) }
    LaunchedEffect(subfolders) {
        // D26: a subfolder that has gone falls back to All.
        if (state.subfolder != null && subfolders.none { it.path.equals(state.subfolder, true) }) state.subfolder = null
    }
    LaunchedEffect(links) {
        val ids = links.mapTo(HashSet()) { it.id }
        val kept = state.selection.selectedIds.filter { it in ids }.toSet()
        if (kept.size != state.selection.selectedIds.size) state.selection = SelectionState(kept)
    }
    val inFolder = remember(links, state.subfolder) { filterBySubfolder(links, state.subfolder) }
    val products = remember(inFolder) { inFolder.filter { it.category == LinkCategory.PRODUCT } }
    val priced = remember(products) { products.mapNotNull { l -> PriceText.amountOf(l.price)?.let { l to it } } }
    val currencies = remember(priced) { StepRange.currencies(priced.map { PriceText.currencyOf(it.first.price) }) }
    val currency = state.currency?.takeIf { it in currencies } ?: currencies.firstOrNull()
    val stops = remember(priced, currency) {
        StepRange.of(priced.filter { PriceText.currencyOf(it.first.price) == currency }.maxOfOrNull { it.second } ?: 0.0)?.stops
    }
    val range = state.range?.takeIf { stops != null }

    val shownIds = remember(links, state.subfolder, state.sort, range, currency) {
        viewOf(links, state.subfolder, state.sort, range, currency).let { v -> (v.products + v.others).map { it.id } }
    }
    Column(modifier.fillMaxWidth()) {
        if (state.selecting) {
            SelectionTopBar(
                state.selection, shownIds.size, selectionActionsFor(abilities),
                onAction = { actions.onSelectionAction(it, state.selection.selectedIds); state.clearSelection() },
                onSelectAll = { state.selection = state.selection.selectAll(shownIds) },
                onClear = state::clearSelection,
            )
        } else {
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.screenEdge),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                SubfolderButton(subfolders, state.subfolder, links.size, { state.subfolder = it })
                SortButton(state.sort, { state.sort = it }, options = FolderSorts)
                if (stops != null) {
                    TextButton({ state.priceOpen = !state.priceOpen }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                        Icon(StashistaIcons.Filter, null, Modifier.size(18.dp))
                        Text("Price", Modifier.padding(start = Spacing.xs))
                    }
                }
                if (selectionActionsFor(abilities).isNotEmpty() && links.isNotEmpty()) {
                    TextButton({ state.selecting = true }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text("Select") }
                }
                state.subfolder?.let { sub ->
                    TextButton({ actions.onOpenFolder(sub) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                        Text("Open “${sub.folderName()}”", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (stops != null && state.priceOpen && !state.selecting) {
            PricePanel(stops, state.range, currency, currencies, { state.currency = it }, { state.range = it }, { state.priceOpen = false },
                Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.xs))
        }
        val key = ViewKey(state.subfolder, state.sort, range, currency)
        FilteredContent(key, Modifier.weight(1f, fill = true)) { k ->
            val view = viewOf(links, k.subfolder, k.sort, k.range, k.currency)
            val shown = view.products.size + view.others.size
            val filtered = k.subfolder != null || (k.range != null && !k.range.isFull)
            if (shown == 0) {
                if (links.isEmpty()) EmptyState("This folder is empty.", "Long-press any link and choose Add to folder.")
                else EmptyState(
                    "Nothing in ${(k.subfolder ?: path).folderName()}", "No link matches this filter.",
                    actionLabel = "Show all ${plural(links.size, "link")}",
                    onAction = { state.subfolder = null; state.range = null; state.priceOpen = false },
                )
            } else {
                PageGrid(view, users, creatorImages, filtered, links.size, abilities, path, state, actions)
            }
        }
    }
}

private data class ViewKey(val subfolder: String?, val sort: LinkSort, val range: StepRange?, val currency: String?)
private class View(val products: List<LinkItem>, val others: List<LinkItem>)

private fun viewOf(links: List<LinkItem>, subfolder: String?, sort: LinkSort, range: StepRange?, currency: String?): View {
    val sorted = sortLinks(filterBySubfolder(links, subfolder), sort)
    val (products, others) = sorted.partition { it.category == LinkCategory.PRODUCT }
    val kept = StepRange.filter(products, range, currency) { l ->
        PriceText.amountOf(l.price)?.let { Measure(it, it, PriceText.currencyOf(l.price)) }
    }.items
    return View(kept, others)
}

private fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PageGrid(
    view: View,
    users: FolderNode?,
    creatorImages: List<String?>,
    filtered: Boolean,
    total: Int,
    abilities: Set<SourceAbility>,
    path: String,
    state: FolderPageState,
    actions: FolderPageActions,
) {
    val colors = StashistaTheme.colors
    var menuFor by remember { mutableStateOf<LinkItem?>(null) }
    val canCart = SourceAbility.EDIT_LINKS in abilities
    fun open(link: LinkItem) {
        if (state.selecting) {
            state.selection = state.selection.toggle(link.id)
        } else actions.onLinkAction(LinkAction.OPEN, link)
    }
    fun hold(link: LinkItem) {
        if (state.selecting) state.selection = state.selection.toggle(link.id) else menuFor = link
    }
    LazyVerticalGrid(
        Fraction6,
        Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.screenEdge),
        horizontalArrangement = Arrangement.spacedBy(Spacing.gridGap),
        verticalArrangement = Arrangement.spacedBy(Spacing.gridGap),
    ) {
        if (filtered) item(span = { GridItemSpan(6) }) {
            Text(
                "${view.products.size + view.others.size} of $total links",
                Modifier.padding(bottom = Spacing.xs),
                style = MaterialTheme.typography.bodySmall.tabular(), color = colors.text2,
            )
        }
        if (users != null) item(span = { GridItemSpan(6) }) { UsersCard(users, creatorImages) { actions.onOpenCreators(users.creatorPlatform.orEmpty()) } }
        if (view.products.isNotEmpty()) {
            item(span = { GridItemSpan(6) }) { SectionTitle("Products · ${view.products.size}") }
            items(view.products, key = { "p" + if (it.id != 0L) "i${it.id}" else "k${it.canonicalKey}" }, span = { GridItemSpan(3) }) { link ->
                ProductCard(
                    link, { open(link) },
                    onCartClick = { if (canCart) actions.onLinkAction(if (link.inCart) LinkAction.REMOVE_FROM_CART else LinkAction.ADD_TO_CART, link) },
                    selected = link.id in state.selection, onLongClick = { hold(link) }, showCart = canCart,
                )
            }
        }
        if (view.others.isNotEmpty()) {
            item(span = { GridItemSpan(6) }) { SectionTitle("Links · ${view.others.size}") }
            items(view.others, key = { "l" + if (it.id != 0L) "i${it.id}" else "k${it.canonicalKey}" }, span = { GridItemSpan(2) }) { link ->
                FolderLinkTile(link, { open(link) }, selected = link.id in state.selection, onLongClick = { hold(link) })
            }
        }
    }
    menuFor?.let { link ->
        val tag = path.takeIf { !link.folderPath.insideFolder(path) }
        LinkActionsSheet(
            link, linkActionsFor(link, abilities, tag),
            onAction = { actions.onLinkAction(it, link) },
            onEditTitle = { actions.onEditTitle(link, it) },
            onDismiss = { menuFor = null },
            tag = tag?.folderName(),
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, Modifier.padding(top = Spacing.s).semantics { heading() },
        style = MaterialTheme.typography.titleMedium, color = StashistaTheme.colors.text,
    )
}

/** "Users" or "Channels" card with the creator count; photos overlap when the screen has them (D31). */
@Composable
private fun UsersCard(node: FolderNode, images: List<String?>, onClick: () -> Unit) {
    val colors = StashistaTheme.colors
    val name = node.path.folderName()
    val label = "$name, ${plural(node.creatorCount, "creator")}"
    Row(
        Modifier
            .fillMaxWidth()
            .clip(StashistaTheme.shapes.card)
            .background(colors.surface)
            .border(1.dp, colors.line, StashistaTheme.shapes.card)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .defaultMinSize(minHeight = 64.dp)
            .padding(Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            if (images.isEmpty()) Icon(StashistaIcons.People, null, Modifier.size(Spacing.icon), tint = colors.primary)
            else Row(horizontalArrangement = Arrangement.spacedBy((-12).dp)) {
                images.take(3).forEach { LinkImage(it, node.creatorPlatform.orEmpty(), Modifier.size(32.dp).clip(CircleShape).border(2.dp, colors.surface, CircleShape)) }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall, color = colors.text)
            Text(plural(node.creatorCount, "creator"), style = MaterialTheme.typography.bodySmall, color = colors.text2)
        }
        Icon(StashistaIcons.ChevronRight, null, tint = colors.text2)
    }
}

/** D28. Each part opens that folder; the bar scrolls to the end so the current folder is always in view. */
@Composable
fun Breadcrumb(path: String, onOpen: (String?) -> Unit, modifier: Modifier = Modifier) {
    val colors = StashistaTheme.colors
    val scroll = rememberScrollState()
    LaunchedEffect(path) { scroll.scrollTo(scroll.maxValue) }
    val parts = path.split('/')
    Row(modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        TextButton({ onOpen(null) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text("Folders", maxLines = 1) }
        parts.forEachIndexed { i, name ->
            Icon(StashistaIcons.ChevronRight, null, Modifier.size(16.dp), tint = colors.text2)
            if (i == parts.lastIndex) {
                Text(name, Modifier.padding(horizontal = Spacing.s).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.text, maxLines = 1)
            } else {
                TextButton({ onOpen(parts.take(i + 1).joinToString("/")) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(name, maxLines = 1) }
            }
        }
    }
}

/** D26. "All" plus the direct subfolders that have links, fullest first. */
@Composable
fun SubfolderButton(options: List<SubfolderOption>, selected: String?, total: Int, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val label = options.firstOrNull { it.path.equals(selected, true) }?.name ?: "All"
    Box(modifier) {
        FilledTonalButton(
            { open = true },
            Modifier.defaultMinSize(minHeight = Spacing.touchTarget).semantics { contentDescription = "Subfolder, $label" },
            shape = StashistaTheme.shapes.button,
            enabled = options.isNotEmpty(),
        ) {
            Icon(StashistaIcons.Folder, null, Modifier.size(18.dp))
            Text(label, Modifier.padding(start = Spacing.xs), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(open, { open = false }, shape = StashistaTheme.shapes.menu) {
            ScaledText {
                Column(Modifier.defaultMinSize(minWidth = 240.dp)) {
                    MenuRow("All", selected == null, { onSelect(null); open = false }, total)
                    options.forEach { MenuRow(it.name, it.path.equals(selected, true), { onSelect(it.path); open = false }, it.count) }
                }
            }
        }
    }
}

@Composable
private fun PricePanel(
    stops: List<Double>,
    initial: StepRange?,
    currency: String?,
    currencies: List<String>,
    onCurrency: (String) -> Unit,
    onApplied: (StepRange) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rangeState = rememberStepRangeState(stops, onApplied)
    // The panel closes and opens again; the range the page applies is kept, so the handles start there.
    LaunchedEffect(Unit) { initial?.let { rangeState.range = it.withStops(stops) } }
    StepRangePanel(
        rangeState.range, RangeKind.PRICE, { rangeState.range = it }, rangeState::reset, onDone, modifier,
        currency = currency, currencies = currencies, onCurrency = onCurrency,
    )
}

/** D29. The page's more menu: what shows follows the source's abilities. Delete leaves the page (the screen does that). */
enum class FolderPageAction(val label: String) { ORGANIZE("Organize / Tidy up"), SEND_TO_AI("Send folder to AI"), NEW_SUBFOLDER("New subfolder"), RENAME("Rename"), DELETE("Delete") }

fun folderPageActionsFor(abilities: Set<SourceAbility>): List<FolderPageAction> = buildList {
    if (SourceAbility.ORGANIZE in abilities) { add(FolderPageAction.ORGANIZE); add(FolderPageAction.SEND_TO_AI) }
    if (SourceAbility.EDIT_FOLDERS in abilities) { add(FolderPageAction.NEW_SUBFOLDER); add(FolderPageAction.RENAME); add(FolderPageAction.DELETE) }
}

@Composable
fun FolderPageMenu(abilities: Set<SourceAbility>, onAction: (FolderPageAction) -> Unit, modifier: Modifier = Modifier) {
    val items = folderPageActionsFor(abilities)
    if (items.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton({ open = true }, Modifier.size(Spacing.touchTarget)) { Icon(StashistaIcons.More, "Folder menu", tint = StashistaTheme.colors.text) }
        DropdownMenu(open, { open = false }, shape = StashistaTheme.shapes.menu) {
            ScaledText {
                items.forEach { a -> MenuTextRow(a.label, a == FolderPageAction.DELETE) { open = false; onAction(a) } }
            }
        }
    }
}
