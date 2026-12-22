// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.feature.products

import com.stashista.core.ui.shownTag
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.shelf.Facet
import com.stashista.core.model.shelf.Group
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.ShelfFilter
import com.stashista.core.model.shelf.ShelfList
import com.stashista.core.model.shelf.ShelfSort
import com.stashista.core.model.shelf.TagNames
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.active
import com.stashista.core.ui.cards.GroupTile
import com.stashista.core.ui.cards.MediaCard
import com.stashista.core.ui.cards.cardColumns
import com.stashista.core.ui.cards.cardRows
import com.stashista.core.ui.cards.newItemGlow
import com.stashista.core.ui.cards.sourceIcon
import com.stashista.core.ui.failureText
import com.stashista.core.ui.filter.FilterChoices
import com.stashista.core.ui.filter.PriceBox
import com.stashista.core.ui.filter.facetName
import com.stashista.core.ui.filter.sortName
import com.stashista.core.ui.menu.ItemMenuHost
import com.stashista.core.ui.menu.ItemMenuState
import com.stashista.core.ui.menu.ItemSelectionBar
import com.stashista.core.ui.menu.rememberItemMenuState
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
import com.stashista.core.ui.shell.PlainSheet
import com.stashista.core.ui.shell.SearchField
import com.stashista.core.ui.shell.Segment
import com.stashista.core.ui.shell.SegmentSwitch
import com.stashista.core.ui.shell.SheetChoice
import com.stashista.core.ui.shell.SourceChip
import com.stashista.core.ui.shell.StateMessage
import com.stashista.core.ui.shell.ToastHost
import com.stashista.core.ui.shell.ToastMessage
import com.stashista.core.ui.shell.WaitingStrip
import com.stashista.core.ui.R as CoreR
import com.stashista.core.ui.shell.controlsHeader
import com.stashista.core.ui.shell.shortWindow

private const val TOP_TAGS = 8

private val SORTS = listOf(ShelfSort.NEWEST, ShelfSort.OLDEST, ShelfSort.PRICE_LOW, ShelfSort.PRICE_HIGH, ShelfSort.NAME)

/** The filter chips that open a sheet of tick boxes, in the order shown. */
private val FACETS = listOf(
    Facet.SHOP to StashistaIcons.Store,
    Facet.TYPE to StashistaIcons.Products,
    Facet.BRAND to StashistaIcons.Tag,
    Facet.OCCASION to StashistaIcons.Gift,
    Facet.MORE_TAGS to StashistaIcons.Tag,
    Facet.STOCK to StashistaIcons.Filter,
)

@Composable
fun ProductsScreen(services: AppServices, nav: AppNavigator, requests: SavedStateHandle? = null) {
    val vm: ProductsViewModel = viewModel(factory = viewModelFactory { initializer { ProductsViewModel(services, createSavedStateHandle()) } })
    Shopping(services, nav, vm, requests)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Shopping(services: AppServices, nav: AppNavigator, vm: ProductsViewModel, requests: SavedStateHandle?) {
    val holder = vm.holder
    val tab = vm.tab.collectAsStateWithLifecycle().value
    val filter = holder.filter.collectAsStateWithLifecycle().value
    val tag = holder.tag.collectAsStateWithLifecycle().value
    val list = holder.list.collectAsStateWithLifecycle().value
    val shops = vm.shops.collectAsStateWithLifecycle().value
    val brands = vm.brands.collectAsStateWithLifecycle().value
    val tags = vm.tags.collectAsStateWithLifecycle().value
    val prices = vm.prices.collectAsStateWithLifecycle().value
    val cartCount = vm.cartCount.collectAsStateWithLifecycle().value
    val waiting = vm.waiting.collectAsStateWithLifecycle().value
    val processing = services.pipeline.state.collectAsStateWithLifecycle().value
    val refresh = services.prices.state.collectAsStateWithLifecycle().value
    val dismissed = vm.dismissedNotice.collectAsStateWithLifecycle().value
    val problem = vm.problem.collectAsStateWithLifecycle().value

    val menu = rememberItemMenuState()
    val scroll = rememberLazyListState()
    var sheet by rememberSaveable { mutableStateOf<Facet?>(null) }
    var sorting by rememberSaveable { mutableStateOf(false) }
    var back by remember { mutableStateOf<ScrollPlace?>(null) }
    val items = (list as? Load.Ready)?.value?.items.orEmpty()

    // After a removed tag the old place only exists once the old list is back.
    LaunchedEffect(list, tag) {
        val place = back
        if (place != null && tag == null && items.isNotEmpty()) {
            scroll.requestScrollToItem(place.index, place.offset)
            back = null
        }
    }
    // A chosen currency without enough prices has no price box to switch back with.
    LaunchedEffect(prices) {
        val p = prices ?: return@LaunchedEffect
        if (filter.currency != null && p.currency == filter.currency && (p.currency !in p.currencies || p.stops.size < 3)) {
            holder.update { it.copy(currency = null) }
        }
    }
    BackHandler(menu.selection.active) { menu.clearSelection() }

    // A change of filter starts at the top; the header stays away if it was scrolled away.
    fun top() { if (scroll.firstVisibleItemIndex > 0) scroll.requestScrollToItem(1) }
    fun change(with: (ShelfFilter) -> ShelfFilter) {
        holder.update(with)
        top()
    }
    fun clearAll() {
        holder.clearAll()
        top()
    }

    /** A tile: All with that one filter. */
    fun only(facet: Facet, value: String) {
        holder.clearAll()
        change { it.copy(picks = mapOf(facet to setOf(value))) }
        vm.setTab(TAB_ALL)
    }

    // The message after a price refresh, once it stops running.
    var wasRunning by remember { mutableStateOf(refresh.running) }
    var updated by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(refresh.running) {
        if (wasRunning && !refresh.running) updated = refresh.updated
        wasRunning = refresh.running
    }

    var glow by rememberSaveable { mutableStateOf<Long?>(null) }
    ShelfRequests(requests, onTop = { scroll.scrollToItem(0) }) { asked ->
        menu.clearSelection()
        asked.filter?.let(holder::open)
        if (asked.filter != null || asked.glowId != null) vm.setTab(TAB_ALL)
        glow = asked.glowId
        scroll.requestScrollToItem(0)
    }

    Box(Modifier.fillMaxSize().background(StashistaTheme.colors.background).windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.fillMaxSize()) {
            val selecting = menu.selection.active
            if (selecting) ItemSelectionBar(menu, items)
            BoxWithConstraints(Modifier.weight(1f)) {
                val columns = cardColumns(maxWidth)
                val short = shortWindow()
                LazyColumn(Modifier.fillMaxSize(), scroll, contentPadding = PaddingValues(bottom = Spacing.xxxl)) {
                    if (!selecting) {
                        item(key = "header") {
                            Header(services, nav, vm::refresh, processing.running || refresh.running, cartCount)
                        }
                    }
                    controlsHeader(short) {
                        Column(Modifier.fillMaxWidth().background(StashistaTheme.colors.background)) {
                            SearchField(
                                filter.query,
                                { text ->
                                    if (text.isNotEmpty()) vm.setTab(TAB_ALL)
                                    change { it.copy(query = text) }
                                },
                                stringResource(R.string.products_search),
                            )
                            SegmentSwitch(
                                listOf(
                                    Segment(stringResource(R.string.products_tab_all), StashistaIcons.Grid),
                                    Segment(stringResource(R.string.products_tab_shop), StashistaIcons.Store),
                                    Segment(stringResource(R.string.products_tab_brand), StashistaIcons.Products),
                                    Segment(stringResource(R.string.products_tab_tags), StashistaIcons.Tag),
                                ),
                                tab,
                                { next ->
                                    if (next != tab) {
                                        holder.clearAll()
                                        vm.setTab(next)
                                        top()
                                    }
                                },
                            )
                            if (tab == TAB_ALL) {
                                Chips(
                                    filter, tag,
                                    onSort = { sorting = true },
                                    onSheet = { sheet = it },
                                    onRemoveTag = { back = holder.removeTag() },
                                    onFavourites = { change { it.copy(favourites = !it.favourites) } },
                                )
                            } else {
                                // Without chips the heading needs its own room under the switch.
                                Spacer(Modifier.height(Spacing.s))
                            }
                            if (refresh.running) {
                                Note(
                                    stringResource(R.string.products_refreshing, refresh.done, refresh.total),
                                    Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.xs)
                                        .semantics { liveRegion = LiveRegionMode.Polite },
                                )
                            }
                            WaitingStrip(
                                if (processing.notice?.id == dismissed) processing.copy(notice = null) else processing,
                                waiting,
                                onSync = { services.pipeline.processNow() },
                                onNoticeTimeout = { vm.dismissedNotice.value = processing.notice?.id },
                            )
                        }
                    }
                    val ready = (list as? Load.Ready)?.value
                    val nothingSaved = ready != null && ready.items.isEmpty() && shops?.isEmpty() == true &&
                        filter == ShelfFilter(sort = filter.sort, currency = filter.currency)
                    when {
                        ready == null -> item(key = "load") {
                            LoadContent(list, holder::retry, stringResource(R.string.products_error), { false }, {}) {}
                        }
                        nothingSaved -> item(key = "empty") {
                            StateMessage(
                                stringResource(R.string.products_empty_title),
                                stringResource(R.string.products_empty_body, stringResource(CoreR.string.app_name)),
                                actionLabel = stringResource(R.string.products_how_to_save),
                                onAction = nav::openHowToSave,
                            )
                        }
                        tab == TAB_SHOP -> {
                            item(key = "heading") { HeadingRow(stringResource(R.string.products_your_shops)) }
                            tiles(shops.orEmpty(), { sourceIcon(it, true) }) { only(Facet.SHOP, it) }
                        }
                        tab == TAB_BRAND -> {
                            item(key = "heading") { HeadingRow(stringResource(R.string.products_your_brands)) }
                            tiles(brands, { null }) { only(Facet.BRAND, it) }
                        }
                        tab == TAB_TAGS -> tagTiles(tags) { only(Facet.TAGS, it) }
                        else -> {
                            item(key = "price") {
                                val p = prices
                                PriceBox(
                                    p?.stops.orEmpty(),
                                    filter.minPrice,
                                    filter.maxPrice,
                                    { min, max -> change { it.copy(minPrice = min, maxPrice = max) } },
                                    Modifier.padding(start = Spacing.screenEdge, end = Spacing.screenEdge, bottom = Spacing.xs),
                                    currency = p?.currency,
                                    currencies = p?.currencies.orEmpty(),
                                    onCurrency = { next -> change { it.copy(currency = next, minPrice = null, maxPrice = null) } },
                                )
                                if (p != null && p.stops.isEmpty() && !shops.isNullOrEmpty()) {
                                    Note(stringResource(R.string.products_no_prices), Modifier.padding(horizontal = Spacing.screenEdge))
                                }
                            }
                            allProducts(
                                ready, filter, columns, menu,
                                onOpen = vm::open,
                                onFavourite = vm::favourite,
                                onTag = { name ->
                                    holder.pickTag(name, ScrollPlace(scroll.firstVisibleItemIndex, scroll.firstVisibleItemScrollOffset))
                                    top()
                                },
                                onClear = ::clearAll,
                                ring = { Modifier.newItemGlow(it == glow) { glow = null } },
                            ) { NoMatch(holder, nav, filter.query, ::clearAll) }
                        }
                    }
                }
            }
        }
        val problemText = problem?.let { failureText(it) }
        val refreshed = updated?.let { pluralStringResource(R.plurals.products_refreshed, it, it) }
        val message = remember(problemText, refreshed) { (problemText ?: refreshed)?.let { ToastMessage(it) } }
        ToastHost(
            menu.toast ?: message,
            onDone = {
                when {
                    menu.toast != null -> menu.toastDone()
                    problem != null -> vm.problem.value = null
                    else -> updated = null
                }
            },
            Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.s),
        )
    }
    ItemMenuHost(menu, onEdit = nav::editItem, onViewCart = nav::openCart, onCreateCollection = { nav.editProfile() })

    if (sorting) {
        AppSheet(stringResource(CoreR.string.filter_sort_by), { sorting = false }) {
            SORTS.forEach { sort ->
                SheetChoice(
                    stringResource(sortName(sort)),
                    {
                        change { it.copy(sort = sort) }
                        sorting = false
                    },
                    selected = filter.sort == sort,
                )
            }
        }
    }
    sheet?.let { facet ->
        PlainSheet({ sheet = null }) {
            val choices by remember(facet) { holder.choices(facet) }.collectAsState(emptyList())
            // Core's labels are English; the sheet shows ours and hands the core value back.
            val shown = choices.associateBy { coreLabel(it.value) }
            FilterChoices(
                facet,
                shown.map { (label, choice) -> choice.copy(value = label) },
                choices.map { it.value }.filter { it in filter.picks[facet].orEmpty() }.map { coreLabel(it) }.toSet(),
                onToggle = { label ->
                    shown[label]?.let {
                        holder.toggle(facet, it.value)
                        top()
                    }
                },
                shown = items.size,
                onShow = { sheet = null },
            )
        }
    }
}

private val TAG_FACETS = setOf(Facet.TAGS, Facet.TYPE, Facet.OCCASION, Facet.MORE_TAGS)

/** The fixed English labels of `ShelfQuery`, translated. Names of shops, brands and tags pass through. */
@Composable
private fun coreLabel(value: String): String {
    val id = when (value) {
        "Brand not known" -> R.string.products_brand_unknown
        "In stock" -> R.string.products_stock_in
        "Sold out" -> R.string.products_stock_sold_out
        "Missing price" -> R.string.products_stock_no_price
        else -> return value
    }
    return stringResource(id)
}

@Composable
private fun Header(services: AppServices, nav: AppNavigator, onRefresh: () -> Unit, refreshing: Boolean, cartCount: Int) {
    val me = services.settings.settings.collectAsStateWithLifecycle().value
    AppHeader(
        onSettings = { nav.openSettings() },
        onRefresh = onRefresh,
        onProfile = nav::openProfilePage,
        refreshing = refreshing,
        cartCount = cartCount,
        onCart = nav::openCart,
        picture = { HeaderPicture(me) },
    )
}

@Composable
private fun Chips(
    filter: ShelfFilter,
    tag: String?,
    onSort: () -> Unit,
    onSheet: (Facet) -> Unit,
    onRemoveTag: () -> Unit,
    onFavourites: () -> Unit,
) {
    ChipRow {
        FilterChip(stringResource(sortName(filter.sort)), onSort, icon = StashistaIcons.Sort, trailing = StashistaIcons.ChevronDown)
        if (tag != null) {
            FilterChip(shownTag(tag), onRemoveTag, selected = true, trailing = StashistaIcons.Close, spoken = stringResource(R.string.products_remove_tag, shownTag(tag)))
        }
        FACETS.forEach { (facet, icon) ->
            val picked = filter.picks[facet]?.size ?: 0
            FilterChip(
                stringResource(facetName(facet)),
                { onSheet(facet) },
                selected = if (picked > 0) true else null,
                icon = icon,
                count = picked.takeIf { it > 0 },
                trailing = StashistaIcons.ChevronDown,
            )
        }
        FilterChip(stringResource(R.string.products_favourites), onFavourites, selected = filter.favourites, icon = StashistaIcons.Heart)
    }
}

private fun LazyListScope.allProducts(
    list: ShelfList,
    filter: ShelfFilter,
    columns: Int,
    menu: ItemMenuState,
    onOpen: (LinkItem) -> Unit,
    onFavourite: (LinkItem) -> Unit,
    onTag: (String) -> Unit,
    onClear: () -> Unit,
    ring: @Composable (Long) -> Modifier,
    noMatch: @Composable () -> Unit,
) {
    item(key = "heading") {
        // With one filter alone, what was picked is the heading.
        val only = filter.picks.entries.singleOrNull()
        val one = only?.value?.singleOrNull()
        val count = list.items.size
        val filtered = filter.picks.isNotEmpty() || filter.favourites || filter.minPrice != null || filter.maxPrice != null
        HeadingRow(
            if (one != null) { if (only.key in TAG_FACETS) shownTag(one) else coreLabel(one) } else stringResource(R.string.products_heading),
            count = pluralStringResource(R.plurals.products_count, count, count),
            onClear = onClear.takeIf { filtered },
        )
    }
    item(key = "note") {
        Column(Modifier.padding(start = Spacing.screenEdge, end = Spacing.screenEdge, bottom = Spacing.s)) {
            Note(stringResource(R.string.products_price_note))
            val hidden = list.hiddenOtherCurrency
            if (hidden > 0) Note(pluralStringResource(R.plurals.products_other_currency, hidden, hidden))
        }
    }
    if (list.items.isEmpty()) {
        item(key = "nomatch") { noMatch() }
        return
    }
    val card: @Composable (LinkItem) -> Unit = { link ->
        val tags = remember(link) { TagNames.of(link) }
        MediaCard(
            link,
            tags,
            onOpen = { if (menu.selection.active) menu.select(link.id) else onOpen(link) },
            onOptions = { menu.open(link) },
            onFavourite = { onFavourite(link) },
            onTag = onTag,
            modifier = ring(link.id),
            selected = link.id in menu.selection.selectedIds,
        )
    }
    val split = list.unknownFrom ?: list.items.size
    cardRows(list.items.subList(0, split), columns, { it.id }, content = card)
    if (split < list.items.size) {
        item(key = "unknown") {
            Note(
                stringResource(R.string.products_price_unknown),
                Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.s).semantics { heading() },
            )
        }
        cardRows(list.items.subList(split, list.items.size), columns, { it.id }, content = card)
    }
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = StashistaTheme.colors.text2, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun NoMatch(holder: ShelfHolder, nav: AppNavigator, query: String, onClear: () -> Unit) {
    val elsewhere by remember(holder) { holder.elsewhere }.collectAsState(emptyMap())
    StateMessage(
        stringResource(R.string.products_no_match),
        stringResource(if (query.isNotBlank()) R.string.products_try_word else R.string.products_clear_filters),
        actionLabel = stringResource(CoreR.string.filter_clear_all),
        onAction = onClear,
    ) {
        for ((shelf, count) in elsewhere) {
            OutlineButton(
                stringResource(if (shelf == Shelf.VIDEOS) R.string.products_found_videos else R.string.products_found_others, count),
                { nav.openShelf(shelf, ShelfFilter(query = query)) },
            )
        }
    }
}

private fun LazyListScope.tiles(
    groups: List<Group>,
    icon: (String) -> androidx.compose.ui.graphics.vector.ImageVector?,
    name: @Composable (String) -> String = { coreLabel(it) },
    onPick: (String) -> Unit,
) {
    // Prefixed: a shop or brand may be called like one of the list's own keys.
    cardRows(groups, 2, { "group:" + it.name }, gap = 10.dp) { group ->
        GroupTile(
            name(group.name),
            pluralStringResource(R.plurals.products_count, group.links.size, group.links.size),
            remember(group) { group.links.asSequence().mapNotNull { it.imageUrl }.take(4).toList() },
            { onPick(group.name) },
            icon = icon(group.name),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.tagTiles(tags: List<Group>, onPick: (String) -> Unit) {
    if (tags.isEmpty()) {
        item(key = "notags") { StateMessage(stringResource(R.string.products_no_tags), stringResource(R.string.products_no_tags_body)) }
        return
    }
    item(key = "heading") {
        HeadingRow(stringResource(R.string.products_top_tags), count = pluralStringResource(R.plurals.products_tag_count, tags.size, tags.size))
    }
    tiles(tags.take(TOP_TAGS), { null }, { shownTag(it) }, onPick)
    val more = tags.drop(TOP_TAGS).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    if (more.isEmpty()) return
    item(key = "moreTitle") {
        Note(
            stringResource(R.string.products_more_tags),
            Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.s).semantics { heading() },
        )
    }
    item(key = "more") {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.screenEdge),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.l),
        ) {
            more.forEach { SourceChip("${shownTag(it.name)}  ${it.links.size}", false, { onPick(it.name) }) }
        }
    }
}
