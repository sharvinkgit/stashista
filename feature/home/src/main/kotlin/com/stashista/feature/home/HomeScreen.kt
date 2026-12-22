// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.feature.home

import com.stashista.core.ui.shownTag
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.shelf.Group
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.ShelfFilter
import com.stashista.core.model.shelf.ShelfList
import com.stashista.core.model.shelf.ShelfQuery
import com.stashista.core.model.shelf.ShelfSort
import com.stashista.core.model.shelf.TagNames
import com.stashista.core.ui.LoadingBlocks
import com.stashista.core.ui.active
import com.stashista.core.ui.cards.MediaCard
import com.stashista.core.ui.cards.OtherRow
import com.stashista.core.ui.cards.cardColumns
import com.stashista.core.ui.cards.cardRows
import com.stashista.core.ui.cards.newItemGlow
import com.stashista.core.ui.cards.sourceIcon
import com.stashista.core.ui.failureText
import com.stashista.core.ui.filter.sortName
import com.stashista.core.ui.menu.ItemMenuHost
import com.stashista.core.ui.menu.ItemMenuState
import com.stashista.core.ui.menu.ItemSelectionBar
import com.stashista.core.ui.menu.rememberItemMenuState
import com.stashista.core.ui.shelf.PriceStops
import com.stashista.core.ui.shelf.ScrollPlace
import com.stashista.core.ui.shelf.ShelfHolder
import com.stashista.core.ui.shelf.ShelfRequests
import com.stashista.core.ui.shell.AppHeader
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.ChipRow
import com.stashista.core.ui.shell.FilterChip
import com.stashista.core.ui.shell.HeaderPicture
import com.stashista.core.ui.shell.HeadingRow
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.SearchField
import com.stashista.core.ui.shell.Segment
import com.stashista.core.ui.shell.SegmentSwitch
import com.stashista.core.ui.shell.SheetChoice
import com.stashista.core.ui.shell.SourceChip
import com.stashista.core.ui.shell.StateMessage
import com.stashista.core.ui.shell.ToastHost
import com.stashista.core.ui.shell.ToastMessage
import com.stashista.core.ui.shell.WaitingStrip
import com.stashista.core.ui.shell.controlsHeader
import com.stashista.core.ui.shell.shortWindow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.stashista.core.ui.R as CoreR

@Composable
fun HomeScreen(services: AppServices, nav: AppNavigator, requests: SavedStateHandle? = null) {
    val vm: HomeViewModel = viewModel(factory = viewModelFactory { initializer { HomeViewModel(services, createSavedStateHandle()) } })
    Home(services, nav, vm, requests)
}

/** What the header, the chips and the list of one shelf show. */
private class ShelfUi(
    val holder: ShelfHolder,
    val filter: ShelfFilter,
    val tag: String?,
    val load: Load<ShelfList>,
    val sources: List<String>,
    val prices: PriceStops,
    val elsewhere: Map<Shelf, Int>,
) {
    val shelf = holder.shelf
    val source = filter.picks[holder.sourceFacet]?.singleOrNull()
    val filtered = tag != null || filter.favourites || filter.unseen || filter.short ||
        filter.minPrice != null || filter.maxPrice != null
}

private val DRAWN_APPS = listOf("YouTube", "Instagram", "Pinterest", "Facebook", "TikTok")
private val DRAWN_SHOPS = listOf("Amazon", "Flipkart", "Myntra", "Nykaa", "Meesho")
private val TYPES = listOf("Maps", "Phone numbers", "Websites", "Emails", "Files") // as Shelves.sourceOf names them
private const val MORE_SHOPS = 10
private val PRICE_LIMITS = listOf(500.0, 1_000.0, 2_000.0)

private fun sources(shelf: Shelf, groups: List<Group>, favouriteApps: Set<String>, chosen: String?): List<String> {
    val found = groups.map { it.name }
    val names = when (shelf) {
        Shelf.VIDEOS -> (DRAWN_APPS + (found - DRAWN_APPS.toSet())).sortedByDescending { it in favouriteApps }
        Shelf.SHOPPING -> DRAWN_SHOPS + (found - DRAWN_SHOPS.toSet()).take(MORE_SHOPS)
        Shelf.OTHERS -> TYPES
    }
    return if (chosen == null || chosen in names) names else names + chosen
}

private fun sorts(shelf: Shelf) = when (shelf) {
    Shelf.VIDEOS -> listOf(ShelfSort.NEWEST, ShelfSort.OLDEST, ShelfSort.LONGEST, ShelfSort.SHORTEST)
    Shelf.SHOPPING -> listOf(ShelfSort.NEWEST, ShelfSort.OLDEST, ShelfSort.PRICE_LOW, ShelfSort.PRICE_HIGH)
    Shelf.OTHERS -> listOf(ShelfSort.NEWEST, ShelfSort.OLDEST, ShelfSort.NAME, ShelfSort.SITE)
}

private enum class Sheet { SORT, PRICE }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Home(
    services: AppServices,
    nav: AppNavigator,
    vm: HomeViewModel,
    requests: SavedStateHandle?,
) {
    val menu = rememberItemMenuState()
    val selecting = menu.selection.active
    BackHandler(selecting) { menu.clearSelection() }
    val shelfName = vm.shelfName.collectAsStateWithLifecycle().value
    val shelf = Shelf.valueOf(shelfName)
    val holder = vm.holders.getValue(shelf)
    val settings = services.settings.settings.collectAsStateWithLifecycle().value

    // Keyed, or the first frame after the switch would still show the other list.
    val ui = key(shelf) {
        val filter = holder.filter.collectAsStateWithLifecycle().value
        val tag = holder.tag.collectAsStateWithLifecycle().value
        val load = holder.list.collectAsStateWithLifecycle().value
        val groups by remember { holder.groups(holder.sourceFacet) }.collectAsStateWithLifecycle(emptyList())
        val prices by remember { holder.prices }.collectAsStateWithLifecycle(PriceStops())
        val elsewhere by remember { holder.elsewhere }.collectAsStateWithLifecycle(emptyMap())
        val chosen = filter.picks[holder.sourceFacet]?.singleOrNull()
        ShelfUi(holder, filter, tag, load, sources(shelf, groups, settings?.videoApps.orEmpty(), chosen), prices, elsewhere)
    }

    val libraryEmpty = vm.libraryEmpty.collectAsStateWithLifecycle().value
    val cartCount = vm.cartCount.collectAsStateWithLifecycle().value
    val waiting = vm.waiting.collectAsStateWithLifecycle().value
    val processing = services.pipeline.state.collectAsStateWithLifecycle().value
    val dismissed = vm.dismissedNotice.collectAsStateWithLifecycle().value
    val priceRefresh = services.prices.state.collectAsStateWithLifecycle().value
    val problem = vm.problem.collectAsStateWithLifecycle().value

    // Each list keeps its own place. While loading, a throwaway state, so that a restored place is not cut short.
    val places = Shelf.entries.map { rememberLazyListState() }
    val loadingPlace = rememberLazyListState()
    val listState = if (ui.load is Load.Ready) places[shelf.ordinal] else loadingPlace
    val scope = rememberCoroutineScope()

    /** A changed list starts at its top, under the controls. */
    fun toTop() {
        scope.launch { if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(1) }
    }

    fun change(with: (ShelfFilter) -> ShelfFilter) {
        holder.update(with)
        toTop()
    }

    // The list from before the tag went, and where to scroll in the one that replaces it.
    var back by remember { mutableStateOf<Pair<Load<ShelfList>, ScrollPlace>?>(null) }
    val latest by rememberUpdatedState(ui.load)
    LaunchedEffect(back) {
        val (old, place) = back ?: return@LaunchedEffect
        withTimeoutOrNull(500) { snapshotFlow { latest }.first { it !== old } }
        withFrameNanos { }
        listState.scrollToItem(place.index, place.offset)
        back = null
    }

    val pickTag: (String) -> Unit = { tag ->
        holder.pickTag(tag, ScrollPlace(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset))
        scope.launch { listState.scrollToItem(0) }
    }
    val removeTag = {
        val old = ui.load
        back = old to holder.removeTag()
    }
    val clearAll = {
        holder.clearAll()
        toTop()
    }

    val onOptions: (LinkItem) -> Unit = { link ->
        // Under a tapped tag that is not the main folder, the menu can offer to take the item out of it.
        val folder = ui.tag?.let { tag -> link.tags.firstOrNull { FolderNormalizer.nameOf(it.folderPath).equals(tag, true) } }
        menu.open(link, folder?.folderPath)
    }

    val show: (Shelf) -> Unit = { next ->
        menu.clearSelection()
        vm.show(next)
    }

    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }

    var glow by rememberSaveable { mutableStateOf<Long?>(null) }
    ShelfRequests(requests, onTop = { listState.scrollToItem(0) }) { asked ->
        menu.clearSelection()
        vm.show(asked.shelf)
        asked.filter?.let(vm.holders.getValue(asked.shelf)::open)
        glow = asked.glowId
        places[asked.shelf.ordinal].requestScrollToItem(0)
    }

    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        val columns = cardColumns(maxWidth)
        val short = shortWindow()
        LazyColumn(Modifier.fillMaxSize(), listState, PaddingValues(bottom = Spacing.s)) {
            // While items are ticked the selection bar takes the header's place, in the part that stays.
            item(key = "header") {
                if (!selecting) AppHeader(
                    onSettings = { nav.openSettings() },
                    onRefresh = { vm.refresh(shelf) },
                    onProfile = { nav.openProfilePage() },
                    refreshing = processing.running || (shelf == Shelf.SHOPPING && priceRefresh.running),
                    cartCount = if (shelf == Shelf.SHOPPING) cartCount else null,
                    onCart = { nav.openCart() },
                    picture = { HeaderPicture(settings) },
                )
            }
            controlsHeader(short) {
                Column(Modifier.background(StashistaTheme.colors.background)) {
                    if (selecting) ItemSelectionBar(menu, (ui.load as? Load.Ready)?.value?.items.orEmpty())
                    Controls(ui, vm, ::change, show = show, pickSheet = { sheet = it }, removeTag = removeTag)
                }
            }
            item(key = "strip") {
                WaitingStrip(
                    if (processing.notice?.id == dismissed) processing.copy(notice = null) else processing,
                    waiting,
                    onSync = { services.pipeline.processNow() },
                    onNoticeTimeout = { vm.dismissedNotice.value = processing.notice?.id },
                )
            }
            when (val load = ui.load) {
                Load.Loading -> item(key = "loading") { LoadingBlocks() }
                is Load.Failed -> item(key = "error") {
                    StateMessage(
                        stringResource(R.string.home_error),
                        failureText(load.reason),
                        actionLabel = stringResource(R.string.home_try_again),
                        onAction = holder::retry,
                        announce = true,
                    )
                }
                is Load.Ready -> if (libraryEmpty) {
                    item(key = "nothing") {
                        StateMessage(
                            stringResource(R.string.home_empty_title),
                            stringResource(R.string.home_empty_body, stringResource(CoreR.string.app_name)),
                            actionLabel = stringResource(R.string.home_empty_action),
                            onAction = { nav.openHowToSave() },
                        )
                    }
                } else {
                    heading(ui, load.value, clearAll)
                    if (load.value.items.isEmpty()) {
                        item(key = "nomatch") { NoMatch(ui, onShow = show, onClear = clearAll) }
                    } else {
                        links(ui.shelf, load.value, ui.filter.sort, columns, menu, vm::open, vm::favourite, onOptions, pickTag) {
                            Modifier.newItemGlow(it == glow) { glow = null }
                        }
                    }
                }
            }
        }
        val text = problem?.let { failureText(it) }
        val failed = remember(problem) { text?.let { ToastMessage(it) } }
        ToastHost(
            menu.toast ?: failed,
            onDone = { if (menu.toast != null) menu.toastDone() else vm.problem.value = null },
            Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.s),
        )
    }

    ItemMenuHost(menu, onEdit = nav::editItem, onViewCart = nav::openCart, onCreateCollection = { nav.editProfile() })

    when (sheet) {
        Sheet.SORT -> AppSheet(stringResource(CoreR.string.filter_sort_by), { sheet = null }) {
            sorts(shelf).forEach { sort ->
                SheetChoice(
                    stringResource(sortName(sort)),
                    {
                        change { it.copy(sort = sort) }
                        sheet = null
                    },
                    selected = sort == ui.filter.sort,
                )
            }
        }
        Sheet.PRICE -> AppSheet(stringResource(R.string.home_price), { sheet = null }) {
            PriceChoices(ui.filter, ui.prices.currency) { min, max ->
                change { it.copy(minPrice = min, maxPrice = max) }
                sheet = null
            }
        }
        null -> Unit
    }
}

@Composable
private fun PriceChoices(f: ShelfFilter, currency: String?, choose: (min: Double?, max: Double?) -> Unit) {
    SheetChoice(
        stringResource(R.string.home_price_any),
        { choose(null, null) },
        selected = f.minPrice == null && f.maxPrice == null,
    )
    PRICE_LIMITS.forEach { limit ->
        val max = ShelfQuery.priceUnder(limit)
        SheetChoice(
            stringResource(R.string.home_price_under, PriceDisplay.price(limit, currency)),
            { choose(null, max) },
            selected = f.maxPrice == max,
        )
    }
    val top = PRICE_LIMITS.last()
    SheetChoice(
        stringResource(R.string.home_price_from, PriceDisplay.price(top, currency)),
        { choose(top, null) },
        selected = f.minPrice == top,
    )
}

/** Search, switch, source chips and filter chips; they stay while the list scrolls. */
@Composable
private fun Controls(
    ui: ShelfUi,
    vm: HomeViewModel,
    change: ((ShelfFilter) -> ShelfFilter) -> Unit,
    show: (Shelf) -> Unit,
    pickSheet: (Sheet) -> Unit,
    removeTag: () -> Unit,
) {
    val f = ui.filter
    Column(Modifier.fillMaxWidth().background(StashistaTheme.colors.background)) {
        SearchField(
            f.query,
            { text ->
                vm.search(text)
                change { it } // only scrolls to the top
            },
            stringResource(R.string.home_search),
        )
        SegmentSwitch(
            listOf(
                Segment(stringResource(R.string.home_videos), StashistaIcons.YouTube),
                Segment(stringResource(R.string.home_shopping), StashistaIcons.Products),
                Segment(stringResource(R.string.home_others), StashistaIcons.MoreAcross),
            ),
            selected = ui.shelf.ordinal,
            onSelect = { show(Shelf.entries[it]) },
            Modifier.padding(top = 4.dp),
        )
        key(ui.shelf) {
            ChipRow {
                fun choose(name: String?) {
                    ui.holder.setSource(name)
                    change { it }
                }
                SourceChip(stringResource(R.string.home_source_all), ui.source == null, { choose(null) })
                ui.sources.forEach { name ->
                    SourceChip(sourceLabel(name), name == ui.source, { choose(name) }, icon = chipIcon(ui.shelf, name))
                }
            }
            ChipRow {
                FilterChip(
                    stringResource(sortName(f.sort)),
                    { pickSheet(Sheet.SORT) },
                    icon = StashistaIcons.Sort,
                    trailing = StashistaIcons.ChevronDown,
                )
                ui.tag?.let { tag ->
                    FilterChip(
                        shownTag(tag),
                        removeTag,
                        selected = true,
                        icon = StashistaIcons.Tag,
                        trailing = StashistaIcons.Close,
                        spoken = stringResource(R.string.home_remove_tag, shownTag(tag)),
                    )
                }
                if (ui.shelf == Shelf.VIDEOS) {
                    FilterChip(
                        stringResource(R.string.home_unwatched),
                        { change { it.copy(unseen = !it.unseen) } },
                        selected = f.unseen,
                        icon = StashistaIcons.PlayCircle,
                    )
                    FilterChip(
                        stringResource(R.string.home_short),
                        { change { it.copy(short = !it.short) } },
                        selected = f.short,
                        icon = StashistaIcons.Clock,
                    )
                }
                if (ui.shelf == Shelf.SHOPPING) {
                    FilterChip(
                        priceLabel(f, ui.prices.currency),
                        { pickSheet(Sheet.PRICE) },
                        // Null while no price is chosen: it is then a button that opens a sheet.
                        selected = true.takeIf { f.minPrice != null || f.maxPrice != null },
                        icon = StashistaIcons.Products,
                        trailing = StashistaIcons.ChevronDown,
                    )
                }
                FilterChip(
                    stringResource(R.string.home_favourites),
                    { change { it.copy(favourites = !it.favourites) } },
                    selected = f.favourites,
                    icon = StashistaIcons.Heart,
                )
            }
        }
    }
}

@Composable
private fun priceLabel(f: ShelfFilter, currency: String?): String {
    val max = f.maxPrice
    val min = f.minPrice
    return when {
        max != null -> stringResource(
            R.string.home_price_under,
            PriceDisplay.price(PRICE_LIMITS.firstOrNull { ShelfQuery.priceUnder(it) == max } ?: max, currency),
        )
        min != null -> stringResource(R.string.home_price_from, PriceDisplay.price(min, currency))
        else -> stringResource(R.string.home_price)
    }
}

@Composable
private fun sourceLabel(name: String): String = when (name) {
    "Maps" -> stringResource(R.string.home_type_maps)
    "Phone numbers" -> stringResource(R.string.home_type_phones)
    "Websites" -> stringResource(R.string.home_type_websites)
    "Emails" -> stringResource(R.string.home_type_emails)
    "Files" -> stringResource(R.string.home_type_files)
    else -> name
}

private fun chipIcon(shelf: Shelf, name: String): ImageVector = when (name) {
    "Maps" -> StashistaIcons.Place
    "Phone numbers" -> StashistaIcons.Phone
    "Emails" -> StashistaIcons.Mail
    "Files" -> StashistaIcons.File
    else -> sourceIcon(name, shelf == Shelf.SHOPPING)
}

private fun LazyListScope.heading(ui: ShelfUi, list: ShelfList, onClear: () -> Unit) {
    item(key = "heading") {
        HeadingRow(
            ui.tag?.let { shownTag(it) } ?: ui.source?.let { sourceLabel(it) } ?: stringResource(
                when (ui.shelf) {
                    Shelf.VIDEOS -> R.string.home_all_videos
                    Shelf.SHOPPING -> R.string.home_all_shopping
                    Shelf.OTHERS -> R.string.home_all_others
                },
            ),
            count = pluralStringResource(R.plurals.home_count, list.items.size, list.items.size),
            onClear = onClear.takeIf { ui.filtered },
        )
    }
    if (ui.shelf == Shelf.SHOPPING) {
        item(key = "pricenote") {
            Column(Modifier.padding(start = Spacing.screenEdge, end = Spacing.screenEdge, bottom = Spacing.s)) {
                Note(stringResource(R.string.home_price_note))
                val hidden = list.hiddenOtherCurrency
                if (hidden > 0) Note(pluralStringResource(R.plurals.home_other_currency, hidden, hidden))
            }
        }
    }
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = StashistaTheme.colors.text2, style = MaterialTheme.typography.bodySmall)
}

/** The cards or rows; items with no known length or price come last, under a line saying so. */
private fun LazyListScope.links(
    shelf: Shelf,
    list: ShelfList,
    sort: ShelfSort,
    columns: Int,
    menu: ItemMenuState,
    onOpen: (LinkItem) -> Unit,
    onFavourite: (LinkItem) -> Unit,
    onOptions: (LinkItem) -> Unit,
    onTag: (String) -> Unit,
    ring: @Composable (Long) -> Modifier,
) {
    // While ticking, a tap ticks instead of opening.
    fun tap(link: LinkItem) = if (menu.selection.active) menu.select(link.id) else onOpen(link)
    fun ticked(link: LinkItem) = link.id in menu.selection.selectedIds

    fun part(part: List<LinkItem>) {
        if (shelf == Shelf.OTHERS) {
            items(part, key = { it.id }) { link ->
                OtherRow(
                    link,
                    TagNames.of(link),
                    onOpen = { tap(link) },
                    onOptions = { onOptions(link) },
                    onFavourite = { onFavourite(link) },
                    onTag = onTag,
                    modifier = Modifier.padding(start = Spacing.screenEdge, end = Spacing.screenEdge, bottom = Spacing.gridGap).then(ring(link.id)),
                    selected = ticked(link),
                )
            }
        } else {
            cardRows(part, columns, itemKey = { it.id }) { link ->
                MediaCard(
                    link,
                    TagNames.of(link),
                    onOpen = { tap(link) },
                    onOptions = { onOptions(link) },
                    onFavourite = { onFavourite(link) },
                    onTag = onTag,
                    modifier = ring(link.id),
                    selected = ticked(link),
                )
            }
        }
    }

    val from = list.unknownFrom
    if (from == null) {
        part(list.items)
        return
    }
    part(list.items.subList(0, from))
    item(key = "unknown") {
        val byPrice = sort == ShelfSort.PRICE_LOW || sort == ShelfSort.PRICE_HIGH
        Note(
            stringResource(if (byPrice) R.string.home_price_unknown else R.string.home_length_unknown),
            Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.s),
        )
    }
    part(list.items.subList(from, list.items.size))
}

@Composable
private fun NoMatch(ui: ShelfUi, onShow: (Shelf) -> Unit, onClear: () -> Unit) {
    val searching = ui.filter.query.isNotBlank()
    val narrowed = ui.filtered || ui.source != null
    if (!searching && !narrowed) {
        StateMessage(stringResource(R.string.home_shelf_empty_title), stringResource(R.string.home_shelf_empty_body))
        return
    }
    StateMessage(
        stringResource(R.string.home_no_matches),
        stringResource(if (searching) R.string.home_no_matches_word else R.string.home_no_matches_filters),
    ) {
        if (narrowed) OutlineButton(stringResource(CoreR.string.shell_clear_all), onClear)
        if (searching) {
            ui.elsewhere.forEach { (shelf, count) ->
                val label = when (shelf) {
                    Shelf.VIDEOS -> R.string.home_found_videos
                    Shelf.SHOPPING -> R.string.home_found_shopping
                    Shelf.OTHERS -> R.string.home_found_others
                }
                OutlineButton(stringResource(label, count), { onShow(shelf) })
            }
        }
    }
}
