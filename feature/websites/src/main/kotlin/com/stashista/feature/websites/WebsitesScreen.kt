// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.feature.websites

import com.stashista.core.ui.shownTag
import com.stashista.core.ui.cards.filterMotion
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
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
import com.stashista.core.model.LinkKind
import com.stashista.core.model.Load
import com.stashista.core.model.StepRange
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.ShelfFilter
import com.stashista.core.model.shelf.ShelfSort
import com.stashista.core.model.shelf.TagNames
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.RangeKind
import com.stashista.core.ui.active
import com.stashista.core.ui.cards.OtherRow
import com.stashista.core.ui.cards.newItemGlow
import com.stashista.core.ui.cards.otherDetail
import com.stashista.core.ui.failureText
import com.stashista.core.ui.filter.RangeSheetContent
import com.stashista.core.ui.filter.sortName
import com.stashista.core.ui.menu.ItemMenuHost
import com.stashista.core.ui.menu.ItemSelectionBar
import com.stashista.core.ui.menu.rememberItemMenuState
import com.stashista.core.ui.shelf.ScrollPlace
import com.stashista.core.ui.shelf.ShelfRequests
import com.stashista.core.ui.shell.AppHeader
import com.stashista.core.ui.shell.ChipRow
import com.stashista.core.ui.shell.FilterChip
import com.stashista.core.ui.shell.HeaderPicture
import com.stashista.core.ui.shell.HeadingRow
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PlainSheet
import com.stashista.core.ui.shell.SearchField
import com.stashista.core.ui.shell.SourceChip
import com.stashista.core.ui.shell.StateMessage
import com.stashista.core.ui.shell.ToastHost
import com.stashista.core.ui.shell.ToastMessage
import com.stashista.core.ui.shell.WaitingStrip
import com.stashista.core.ui.shell.controlsHeader
import com.stashista.core.ui.shell.shortWindow
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import com.stashista.core.ui.R as CoreR

private const val SHOP_DELAY_MILLIS = 700L

/** Each tap on the sort chip takes the next one. */
private val SORTS = listOf(ShelfSort.NEWEST, ShelfSort.OLDEST, ShelfSort.NAME, ShelfSort.SITE)

/** Names as `Shelves.sourceOf` gives them. */
private val TYPES = listOf(
    Triple("Maps", R.string.websites_type_maps, StashistaIcons.Place),
    Triple("Phone numbers", R.string.websites_type_phones, StashistaIcons.Phone),
    Triple(TYPE_WEBSITES, R.string.websites_type_websites, StashistaIcons.Websites),
    Triple("Emails", R.string.websites_type_emails, StashistaIcons.Mail),
    Triple("Files", R.string.websites_type_files, StashistaIcons.File),
)

/** The Others tab (module name kept from v1.2 Websites). */
@Composable
fun WebsitesScreen(services: AppServices, nav: AppNavigator, requests: SavedStateHandle? = null) {
    val vm: WebsitesViewModel = viewModel(factory = viewModelFactory { initializer { WebsitesViewModel(services, createSavedStateHandle()) } })
    Others(services, nav, vm, requests)
}

@OptIn(ExperimentalFoundationApi::class, FlowPreview::class)
@Composable
private fun Others(services: AppServices, nav: AppNavigator, vm: WebsitesViewModel, requests: SavedStateHandle?) {
    val holder = vm.holder
    val filter = holder.filter.collectAsStateWithLifecycle().value
    val tag = holder.tag.collectAsStateWithLifecycle().value
    val load = vm.view.collectAsStateWithLifecycle().value
    val empty = vm.empty.collectAsStateWithLifecycle().value
    val waiting = vm.waiting.collectAsStateWithLifecycle().value
    val processing = services.pipeline.state.collectAsStateWithLifecycle().value
    val dismissed = vm.dismissedNotice.collectAsStateWithLifecycle().value
    val problem = vm.problem.collectAsStateWithLifecycle().value

    val menu = rememberItemMenuState()
    val scroll = rememberLazyListState()
    var pricing by rememberSaveable { mutableStateOf(false) }
    var back by remember { mutableStateOf<ScrollPlace?>(null) }
    val view = (load as? Load.Ready)?.value
    val items = view?.list?.items.orEmpty()
    val type = filter.picks[holder.sourceFacet]?.singleOrNull()

    // F18, never with AI.
    LaunchedEffect(vm) {
        vm.shopDomains.distinctUntilChanged().debounce(SHOP_DELAY_MILLIS)
            .collect { if (it.isNotEmpty()) services.prices.refreshShopRangesSoon(it) }
    }
    // After a removed tag the old place only exists once the old list is back.
    LaunchedEffect(load, tag) {
        val place = back
        if (place != null && tag == null && items.isNotEmpty()) {
            scroll.requestScrollToItem(place.index, place.offset)
            back = null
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
        vm.clearAll()
        top()
    }
    fun choose(name: String?) {
        vm.setType(name)
        top()
    }

    var glow by rememberSaveable { mutableStateOf<Long?>(null) }
    ShelfRequests(requests, onTop = { scroll.scrollToItem(0) }) { asked ->
        menu.clearSelection()
        asked.filter?.let(holder::open)
        glow = asked.glowId
        scroll.requestScrollToItem(0)
    }

    Box(Modifier.fillMaxSize().background(StashistaTheme.colors.background).windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.fillMaxSize()) {
            val selecting = menu.selection.active
            if (selecting) ItemSelectionBar(menu, items)
            val short = shortWindow()
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), scroll, contentPadding = PaddingValues(bottom = Spacing.xxxl)) {
                if (!selecting) {
                    item(key = "header") {
                        Header(services, nav, { services.pipeline.processNow() }, processing.running)
                    }
                }
                controlsHeader(short) {
                    Column(Modifier.fillMaxWidth().background(StashistaTheme.colors.background)) {
                        SearchField(filter.query, { text -> change { it.copy(query = text) } }, stringResource(R.string.websites_search))
                        ChipRow {
                            SourceChip(stringResource(R.string.websites_all), type == null, { choose(null) })
                            TYPES.forEach { (name, label, icon) ->
                                SourceChip(stringResource(label), type == name, { choose(name) }, icon = icon)
                            }
                        }
                        ChipRow {
                            FilterChip(
                                stringResource(sortName(filter.sort)),
                                { change { it.copy(sort = SORTS[(SORTS.indexOf(it.sort) + 1) % SORTS.size]) } },
                                icon = StashistaIcons.Sort,
                            )
                            tag?.let {
                                FilterChip(
                                    it,
                                    { back = holder.removeTag() },
                                    selected = true,
                                    trailing = StashistaIcons.Close,
                                    spoken = stringResource(R.string.websites_remove_tag, it),
                                )
                            }
                            if (type == TYPE_WEBSITES) {
                                FilterChip(
                                    stringResource(R.string.websites_unread),
                                    { change { it.copy(unseen = !it.unseen) } },
                                    selected = filter.unseen,
                                    icon = StashistaIcons.PlayCircle,
                                )
                            }
                            FilterChip(
                                stringResource(R.string.websites_favourites),
                                { change { it.copy(favourites = !it.favourites) } },
                                selected = filter.favourites,
                                icon = StashistaIcons.Heart,
                            )
                            val price = view?.price
                            if (type == TYPE_WEBSITES && tag == null && price != null) {
                                FilterChip(
                                    stringResource(CoreR.string.filter_shop_prices),
                                    { pricing = true },
                                    selected = if (price.scale.isFull) null else true,
                                    icon = StashistaIcons.Filter,
                                    trailing = StashistaIcons.ChevronDown,
                                )
                            }
                        }
                        WaitingStrip(
                            if (processing.notice?.id == dismissed) processing.copy(notice = null) else processing,
                            waiting,
                            onSync = { services.pipeline.processNow() },
                            onNoticeTimeout = { vm.dismissedNotice.value = processing.notice?.id },
                        )
                    }
                }
                val filtered = tag != null || filter.favourites || filter.unseen ||
                    (type == TYPE_WEBSITES && view?.price?.scale?.isFull == false)
                when {
                    view == null -> item(key = "load") {
                        LoadContent(load, holder::retry, stringResource(R.string.websites_error), { false }, {}) {}
                    }
                    empty == true -> item(key = "empty") {
                        StateMessage(
                            stringResource(R.string.websites_empty_title),
                            stringResource(R.string.websites_empty_body, stringResource(CoreR.string.app_name)),
                            actionLabel = stringResource(R.string.websites_how_to_save),
                            onAction = nav::openHowToSave,
                        )
                    }
                    else -> {
                        item(key = "heading") {
                            HeadingRow(
                                tag?.let { shownTag(it) } ?: TYPES.firstOrNull { it.first == type }?.let { stringResource(it.second) }
                                    ?: stringResource(R.string.websites_heading),
                                count = pluralStringResource(R.plurals.websites_count, items.size, items.size),
                                onClear = ::clearAll.takeIf { filtered },
                            )
                        }
                        if (view.hiddenOtherCurrency > 0) {
                            item(key = "hidden") {
                                Text(
                                    pluralStringResource(
                                        R.plurals.websites_other_currency, view.hiddenOtherCurrency, view.hiddenOtherCurrency,
                                    ),
                                    Modifier.padding(horizontal = Spacing.screenEdge),
                                    color = StashistaTheme.colors.text2,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        if (items.isEmpty()) {
                            item(key = "nomatch") {
                                NoMatch(vm, nav, filter.query, filtered || type != null, ::clearAll)
                            }
                        }
                        items(items, key = { it.id }) { link ->
                            val tags = remember(link) { TagNames.of(link) }
                            val badge = view.badges[link.id].takeIf { link.kind == LinkKind.LINK }
                            OtherRow(
                                link,
                                tags,
                                onOpen = { if (menu.selection.active) menu.select(link.id) else vm.open(link) },
                                onOptions = { menu.open(link) },
                                onFavourite = { vm.favourite(link) },
                                onTag = { name ->
                                    holder.pickTag(name, ScrollPlace(scroll.firstVisibleItemIndex, scroll.firstVisibleItemScrollOffset))
                                    top()
                                },
                                modifier = filterMotion().padding(start = Spacing.screenEdge, end = Spacing.screenEdge, bottom = Spacing.gridGap)
                                    .newItemGlow(link.id == glow) { glow = null },
                                selected = link.id in menu.selection.selectedIds,
                                detail = detailOf(link, badge),
                            )
                        }
                    }
                }
            }
        }
        val text = problem?.let { failureText(it) }
        val failed = remember(text) { text?.let { ToastMessage(it) } }
        ToastHost(
            menu.toast ?: failed,
            onDone = { if (menu.toast != null) menu.toastDone() else vm.problem.value = null },
            Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.s),
        )
    }
    ItemMenuHost(menu, onEdit = nav::editItem, onViewCart = nav::openCart, onCreateCollection = { nav.editProfile() })

    val price = view?.price
    if (pricing && price != null) {
        PlainSheet({ pricing = false }) {
            // Held here while open, so a handle does not wait for the list to be worked out again.
            var held by remember(price.currency) { mutableStateOf(price.scale) }
            fun set(next: StepRange) {
                held = next
                vm.setRange(next)
            }
            RangeSheetContent(
                held, RangeKind.PRICE, ::set, { set(held.reset()) }, { pricing = false },
                currency = price.currency, currencies = price.currencies, onCurrency = vm::setCurrency,
            )
        }
    }
}

private fun detailOf(link: LinkItem, badge: String?): String =
    listOfNotNull(otherDetail(link).takeIf { it.isNotBlank() }, badge).joinToString(" · ")

@Composable
private fun NoMatch(vm: WebsitesViewModel, nav: AppNavigator, query: String, narrowed: Boolean, onClear: () -> Unit) {
    val elsewhere by remember(vm) { vm.holder.elsewhere }.collectAsState(emptyMap())
    StateMessage(
        stringResource(R.string.websites_no_match),
        stringResource(if (query.isNotBlank()) R.string.websites_try_word else R.string.websites_clear_filters),
        actionLabel = stringResource(CoreR.string.filter_clear_all).takeIf { narrowed },
        onAction = onClear,
    ) {
        for ((shelf, count) in elsewhere) {
            OutlineButton(
                stringResource(if (shelf == Shelf.VIDEOS) R.string.websites_found_videos else R.string.websites_found_shopping, count),
                { nav.openShelf(shelf, ShelfFilter(query = query)) },
            )
        }
    }
}

@Composable
private fun Header(services: AppServices, nav: AppNavigator, onRefresh: () -> Unit, refreshing: Boolean) {
    val me = services.settings.settings.collectAsStateWithLifecycle().value
    AppHeader(
        onSettings = { nav.openSettings() },
        onRefresh = onRefresh,
        onProfile = nav::openProfilePage,
        refreshing = refreshing,
        picture = { HeaderPicture(me) },
    )
}
