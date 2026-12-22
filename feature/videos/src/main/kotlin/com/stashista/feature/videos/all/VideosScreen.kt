// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.feature.videos.all

import com.stashista.core.ui.shownTag
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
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
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.ProcessingState
import com.stashista.core.model.StepRange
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
import com.stashista.core.ui.filter.RangeSheetContent
import com.stashista.core.ui.filter.facetName
import com.stashista.core.ui.filter.sortName
import com.stashista.core.ui.menu.ItemMenuHost
import com.stashista.core.ui.menu.ItemMenuState
import com.stashista.core.ui.menu.ItemSelectionBar
import com.stashista.core.ui.menu.rememberItemMenuState
import com.stashista.core.ui.shelf.ScrollPlace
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
import com.stashista.core.ui.shell.controlsHeader
import com.stashista.core.ui.shell.shortWindow
import com.stashista.feature.videos.R
import com.stashista.feature.videos.creator.CreatorSort
import com.stashista.feature.videos.creator.Person
import com.stashista.feature.videos.creator.creatorRows

private const val TOP_TAGS = 8
private const val MATCHES = 10

private val VIDEO_SORTS = listOf(ShelfSort.NEWEST, ShelfSort.OLDEST, ShelfSort.LONGEST, ShelfSort.SHORTEST, ShelfSort.NAME)

private enum class Sheet { SORT, APP, CREATOR, TAGS, LENGTH, CREATOR_SORT, CREATOR_APP, FOLLOWERS }

private val Sheet.facet: Facet?
    get() = when (this) {
        Sheet.APP -> Facet.APP
        Sheet.CREATOR -> Facet.CREATOR
        Sheet.TAGS -> Facet.TAGS
        Sheet.LENGTH -> Facet.LENGTH
        else -> null
    }

@Composable
internal fun VideosScreen(services: AppServices, nav: AppNavigator, requests: SavedStateHandle? = null) {
    val vm: VideosViewModel = viewModel(factory = viewModelFactory { initializer { VideosViewModel(services, createSavedStateHandle()) } })
    val holder = vm.holder
    val tab = vm.tab.collectAsStateWithLifecycle().value
    val filter = holder.filter.collectAsStateWithLifecycle().value
    val tag = holder.tag.collectAsStateWithLifecycle().value
    val list = holder.list.collectAsStateWithLifecycle().value
    val apps = vm.appGroups.collectAsStateWithLifecycle().value
    val tags = vm.tagGroups.collectAsStateWithLifecycle().value
    val creators = vm.creators.collectAsStateWithLifecycle().value
    val processing = vm.processing.collectAsStateWithLifecycle().value
    val waiting = vm.waiting.collectAsStateWithLifecycle().value
    val notice = vm.notice.collectAsStateWithLifecycle().value

    val problem = vm.problem.collectAsStateWithLifecycle().value

    val me = services.settings.settings.collectAsStateWithLifecycle().value
    val menu = rememberItemMenuState()
    val scroll = rememberLazyListState()
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    var back by remember { mutableStateOf<ScrollPlace?>(null) }
    val items = (list as? Load.Ready)?.value?.items.orEmpty()

    LaunchedEffect(tab) { if (tab == TAB_CREATOR) vm.creatorsShown() }
    // After a removed tag the old place only exists once the old list is back.
    LaunchedEffect(list, tag) {
        val place = back
        if (place != null && tag == null && items.size > 0) {
            scroll.requestScrollToItem(place.index, place.offset)
            back = null
        }
    }
    BackHandler(menu.selection.active) { menu.clearSelection() }

    // A change of filter starts at the top; the header stays away if it was scrolled away.
    fun top() { if (scroll.firstVisibleItemIndex > 0) scroll.requestScrollToItem(1) }
    fun change(action: () -> Unit) {
        action()
        top()
    }
    fun showTab(next: Int) {
        if (next == tab) return
        holder.clearAll()
        vm.setTab(next)
        top()
    }

    /** A tile or chip: All with that one filter. */
    fun only(facet: Facet, value: String) = change {
        holder.clearAll()
        holder.update { ShelfFilter(sort = it.sort, currency = it.currency, picks = mapOf(facet to setOf(value))) }
        vm.setTab(TAB_ALL)
    }

    var glow by rememberSaveable { mutableStateOf<Long?>(null) }
    ShelfRequests(requests, onTop = { scroll.scrollToItem(0) }) { asked ->
        menu.clearSelection()
        asked.filter?.let(holder::open)
        if (asked.filter != null || asked.glowId != null) vm.setTab(TAB_ALL)
        glow = asked.glowId
        scroll.requestScrollToItem(0)
    }
    val favouriteApps = me?.videoApps.orEmpty()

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
                            AppHeader(
                                onSettings = { nav.openSettings() },
                                onRefresh = vm::refresh,
                                onProfile = nav::openProfilePage,
                                refreshing = processing.running,
                                picture = { HeaderPicture(me) },
                            )
                        }
                    }
                    controlsHeader(short) {
                        Controls(
                            filter.query,
                            tab,
                            onQuery = { text ->
                                change {
                                    holder.update { it.copy(query = text) }
                                    if (text.isNotEmpty()) vm.setTab(TAB_ALL)
                                }
                            },
                            onTab = ::showTab,
                        ) {
                            when (tab) {
                                TAB_ALL -> AllChips(
                                    filter, tag,
                                    onSheet = { sheet = it },
                                    onRemoveTag = { back = holder.removeTag() },
                                    onUnseen = { change { holder.update { it.copy(unseen = !it.unseen) } } },
                                    onShort = { change { holder.update { it.copy(short = !it.short) } } },
                                    onFavourites = { change { holder.update { it.copy(favourites = !it.favourites) } } },
                                )
                                TAB_CREATOR -> (creators as? Load.Ready)?.value?.takeIf { it.all.isNotEmpty() }?.let {
                                    CreatorChips(it, onSheet = { s -> sheet = s })
                                }
                            }
                            // Without chips the heading needs its own room under the switch.
                            if (tab == TAB_APP || tab == TAB_TAGS) Spacer(Modifier.height(Spacing.s))
                            WaitingStrip(
                                ProcessingState(processing.running, processing.current, processing.total, notice),
                                waiting, vm::refresh, vm::noticeShown,
                            )
                        }
                    }
                    val ready = (list as? Load.Ready)?.value
                    val nothingSaved = ready != null && ready.items.isEmpty() && filter == ShelfFilter(sort = filter.sort, currency = filter.currency) &&
                        apps.isEmpty()
                    when {
                        ready == null -> item(key = "load") {
                            LoadContent(list, vm::retry, stringResource(R.string.videos_error), { false }, {}) {}
                        }
                        nothingSaved -> item(key = "empty") {
                            val appName = stringResource(com.stashista.core.ui.R.string.app_name)
                            StateMessage(
                                stringResource(R.string.videos_empty_title),
                                stringResource(R.string.videos_empty_body, appName),
                                actionLabel = stringResource(R.string.videos_how_to_save),
                                onAction = nav::openHowToSave,
                            )
                        }
                        // Favourite video apps come first.
                        tab == TAB_APP -> appTiles(apps.sortedByDescending { it.name in favouriteApps }) { only(Facet.APP, it) }
                        tab == TAB_TAGS -> tagTiles(tags) { only(Facet.TAGS, it) }
                        tab == TAB_CREATOR -> creatorList(creators, vm, nav)
                        else -> allVideos(
                            ready, filter, columns, menu, vm,
                            onTag = { name ->
                                change { holder.pickTag(name, ScrollPlace(scroll.firstVisibleItemIndex, scroll.firstVisibleItemScrollOffset)) }
                            },
                            matches = matching((creators as? Load.Ready)?.value?.all.orEmpty(), filter.query),
                            onCreator = { only(Facet.CREATOR, it) },
                            onClear = { change { holder.clearAll() } },
                            ring = { Modifier.newItemGlow(it == glow) { glow = null } },
                        ) {
                            NoMatch(holder, nav, filter.query) { change { holder.clearAll() } }
                        }
                    }
                }
            }
        }
        ProblemToast(problem, vm::problemShown, Modifier.align(Alignment.BottomCenter))
        ToastHost(menu.toast, menu::toastDone, Modifier.align(Alignment.BottomCenter))
    }
    ItemMenuHost(menu, onEdit = nav::editItem, onViewCart = nav::openCart, onCreateCollection = { nav.editProfile() })

    val close = { sheet = null }
    val open = sheet
    val facet = open?.facet
    val state = (creators as? Load.Ready)?.value
    when {
        open == null -> Unit
        facet != null -> PlainSheet(close) {
            val choices by remember(facet) { holder.choices(facet) }.collectAsState(emptyList())
            // Core's labels are English; the sheet shows ours and hands the core value back.
            val shown = choices.associateBy { coreLabel(it.value) }
            FilterChoices(
                facet,
                shown.map { (label, choice) -> choice.copy(value = label) },
                choices.map { it.value }.filter { it in filter.picks[facet].orEmpty() }.map { coreLabel(it) }.toSet(),
                onToggle = { label -> shown[label]?.let { change { holder.toggle(facet, it.value) } } },
                shown = items.size,
                onShow = close,
                videos = true,
            )
        }
        open == Sheet.SORT -> AppSheet(stringResource(com.stashista.core.ui.R.string.filter_sort_by), close) {
            VIDEO_SORTS.forEach { sort ->
                SheetChoice(stringResource(sortName(sort)), { change { holder.update { it.copy(sort = sort) } }; close() }, selected = filter.sort == sort)
            }
        }
        state == null -> Unit
        open == Sheet.CREATOR_SORT -> AppSheet(stringResource(com.stashista.core.ui.R.string.filter_sort_by), close) {
            CreatorSort.entries.forEach { sort ->
                SheetChoice(stringResource(sort.label()), { change { vm.setSort(sort) }; close() }, selected = state.sort == sort)
            }
        }
        open == Sheet.CREATOR_APP -> AppSheet(stringResource(facetName(Facet.APP)), close) {
            SheetChoice(stringResource(R.string.videos_all_apps), { change { vm.setApp(null) }; close() }, selected = state.app == null)
            state.all.flatMap { it.apps }.distinct().sorted().forEach { app ->
                SheetChoice(app, { change { vm.setApp(app) }; close() }, selected = state.app.equals(app, ignoreCase = true))
            }
        }
        open == Sheet.FOLLOWERS -> state.range?.let { range ->
            PlainSheet(close) {
                // Held here while open, so a handle does not wait for the list to be worked out again.
                var held by remember { mutableStateOf(range) }
                fun set(next: StepRange) {
                    held = next
                    vm.setRange(next)
                }
                RangeSheetContent(held, com.stashista.core.ui.RangeKind.FOLLOWERS, ::set, { set(held.reset()) }, close)
            }
        }
    }
}

@Composable
private fun Controls(query: String, tab: Int, onQuery: (String) -> Unit, onTab: (Int) -> Unit, below: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(StashistaTheme.colors.background)) {
        SearchField(query, onQuery, stringResource(R.string.videos_search))
        SegmentSwitch(
            listOf(
                Segment(stringResource(R.string.videos_tab_all), StashistaIcons.Grid),
                Segment(stringResource(R.string.videos_tab_app), StashistaIcons.Device),
                Segment(stringResource(R.string.videos_tab_creator), StashistaIcons.Person),
                Segment(stringResource(R.string.videos_tab_tags), StashistaIcons.Tag),
            ),
            tab,
            onTab,
        )
        below()
    }
}

@Composable
private fun AllChips(
    filter: ShelfFilter,
    tag: String?,
    onSheet: (Sheet) -> Unit,
    onRemoveTag: () -> Unit,
    onUnseen: () -> Unit,
    onShort: () -> Unit,
    onFavourites: () -> Unit,
) {
    ChipRow {
        FilterChip(stringResource(sortName(filter.sort)), { onSheet(Sheet.SORT) }, icon = StashistaIcons.Sort, trailing = StashistaIcons.ChevronDown)
        if (tag != null) {
            FilterChip(shownTag(tag), onRemoveTag, selected = true, trailing = StashistaIcons.Close, spoken = stringResource(R.string.videos_remove_tag, shownTag(tag)))
        }
        for ((sheet, icon) in listOf(
            Sheet.APP to StashistaIcons.Device,
            Sheet.CREATOR to StashistaIcons.Person,
            Sheet.TAGS to StashistaIcons.Tag,
            Sheet.LENGTH to StashistaIcons.Clock,
        )) {
            val facet = sheet.facet ?: continue
            val picked = filter.picks[facet]?.size ?: 0
            FilterChip(
                stringResource(facetName(facet)),
                { onSheet(sheet) },
                selected = if (picked > 0) true else null,
                icon = icon,
                count = picked.takeIf { it > 0 },
                trailing = StashistaIcons.ChevronDown,
            )
        }
        FilterChip(stringResource(R.string.videos_unwatched), onUnseen, selected = filter.unseen, icon = StashistaIcons.PlayCircle)
        FilterChip(stringResource(R.string.videos_short), onShort, selected = filter.short, icon = StashistaIcons.Play)
        FilterChip(stringResource(R.string.videos_favourites), onFavourites, selected = filter.favourites, icon = StashistaIcons.Heart)
    }
}

private fun CreatorSort.label() = when (this) {
    CreatorSort.SAVED -> R.string.videos_sort_saved
    CreatorSort.FOLLOWERS -> R.string.videos_sort_followers
    CreatorSort.NAME -> R.string.videos_sort_name
}

@Composable
private fun CreatorChips(state: CreatorsState, onSheet: (Sheet) -> Unit) {
    ChipRow {
        FilterChip(stringResource(state.sort.label()), { onSheet(Sheet.CREATOR_SORT) }, icon = StashistaIcons.Sort, trailing = StashistaIcons.ChevronDown)
        FilterChip(
            state.app ?: stringResource(facetName(Facet.APP)),
            { onSheet(Sheet.CREATOR_APP) },
            selected = if (state.app != null) true else null,
            icon = StashistaIcons.Device,
            trailing = StashistaIcons.ChevronDown,
        )
        if (state.range != null) {
            FilterChip(
                stringResource(com.stashista.core.ui.R.string.filter_followers),
                { onSheet(Sheet.FOLLOWERS) },
                selected = if (state.range.isFull) null else true,
                icon = StashistaIcons.People,
                trailing = StashistaIcons.ChevronDown,
            )
        }
    }
}

internal fun matching(people: List<Person>, query: String): List<Person> {
    val text = query.trim()
    if (text.isEmpty()) return emptyList()
    return people.filter { p ->
        p.key != null && (p.name.contains(text, true) || p.creators.any { it.handle.contains(text, true) })
    }.sortedByDescending { it.videos.size }.take(MATCHES)
}

private fun LazyListScope.allVideos(
    list: ShelfList,
    filter: ShelfFilter,
    columns: Int,
    menu: ItemMenuState,
    vm: VideosViewModel,
    onTag: (String) -> Unit,
    matches: List<Person>,
    onCreator: (String) -> Unit,
    onClear: () -> Unit,
    ring: @Composable (Long) -> Modifier,
    noMatch: @Composable () -> Unit,
) {
    if (matches.isNotEmpty()) {
        item(key = "matches") {
            ChipRow { matches.forEach { SourceChip(it.name, false, { onCreator(it.name) }, icon = StashistaIcons.Person) } }
        }
    }
    item(key = "heading") {
        // With one filter alone, what was picked is the heading.
        val only = filter.picks.entries.singleOrNull()
        val one = only?.value?.singleOrNull()
        val count = list.items.size
        HeadingRow(
            if (one != null) { if (only.key == Facet.TAGS) shownTag(one) else coreLabel(one) } else stringResource(R.string.videos_heading),
            count = pluralStringResource(R.plurals.videos_count, count, count),
            onClear = onClear.takeIf { filter.picks.isNotEmpty() || filter.unseen || filter.short || filter.favourites },
        )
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
            onOpen = { if (menu.selection.active) menu.select(link.id) else vm.open(link) },
            onOptions = { menu.open(link) },
            onFavourite = { vm.favourite(link) },
            onTag = onTag,
            modifier = ring(link.id),
            selected = link.id in menu.selection.selectedIds,
        )
    }
    val split = list.unknownFrom ?: list.items.size
    cardRows(list.items.subList(0, split), columns, { it.id }, content = card)
    if (split < list.items.size) {
        item(key = "unknown") {
            Text(
                stringResource(R.string.videos_length_unknown),
                Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.s).semantics { heading() },
                color = StashistaTheme.colors.text2,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        cardRows(list.items.subList(split, list.items.size), columns, { it.id }, content = card)
    }
}

@Composable
private fun NoMatch(holder: com.stashista.core.ui.shelf.ShelfHolder, nav: AppNavigator, query: String, onClear: () -> Unit) {
    val elsewhere by remember(holder) { holder.elsewhere }.collectAsState(emptyMap())
    StateMessage(
        stringResource(R.string.videos_no_match),
        stringResource(if (query.isNotBlank()) R.string.videos_try_word else R.string.videos_clear_filters),
        actionLabel = stringResource(com.stashista.core.ui.R.string.filter_clear_all),
        onAction = onClear,
    ) {
        for ((shelf, count) in elsewhere) {
            OutlineButton(
                stringResource(if (shelf == Shelf.SHOPPING) R.string.videos_found_shopping else R.string.videos_found_others, count),
                { nav.openShelf(shelf, ShelfFilter(query = query)) },
            )
        }
    }
}

@Composable
private fun Group.tileCount() = pluralStringResource(R.plurals.videos_count, links.size, links.size)

private fun Group.pictures() = links.asSequence().mapNotNull { it.imageUrl }.take(4).toList()

private fun LazyListScope.tiles(groups: List<Group>, icon: Boolean, onPick: (String) -> Unit) {
    cardRows(groups, 2, { it.name }, gap = 10.dp) { group ->
        GroupTile(
            if (icon) group.name else shownTag(group.name),
            group.tileCount(),
            remember(group) { group.pictures() },
            { onPick(group.name) },
            icon = if (icon) sourceIcon(group.name, false) else null,
        )
    }
}

private fun LazyListScope.appTiles(apps: List<Group>, onPick: (String) -> Unit) {
    item(key = "heading") { HeadingRow(stringResource(R.string.videos_your_apps)) }
    tiles(apps, icon = true, onPick)
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.tagTiles(tags: List<Group>, onPick: (String) -> Unit) {
    if (tags.isEmpty()) {
        item(key = "empty") { StateMessage(stringResource(R.string.videos_no_tags), stringResource(R.string.videos_no_tags_body)) }
        return
    }
    item(key = "heading") {
        HeadingRow(stringResource(R.string.videos_top_tags), count = pluralStringResource(R.plurals.videos_tag_count, tags.size, tags.size))
    }
    tiles(tags.take(TOP_TAGS), icon = false, onPick)
    val more = tags.drop(TOP_TAGS).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    if (more.isEmpty()) return
    item(key = "moreTitle") {
        Text(
            stringResource(R.string.videos_more_tags),
            Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.s).semantics { heading() },
            color = StashistaTheme.colors.text2,
            style = MaterialTheme.typography.bodySmall,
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

private fun LazyListScope.creatorList(load: Load<CreatorsState>, vm: VideosViewModel, nav: AppNavigator) {
    val state = (load as? Load.Ready)?.value
    if (state == null) {
        item(key = "load") { LoadContent(load, vm::retry, stringResource(R.string.videos_creators_error), { false }, {}) {} }
        return
    }
    item(key = "heading") {
        val count = state.shown.count { it.key != null }
        HeadingRow(stringResource(R.string.videos_creators_you_save), count = pluralStringResource(R.plurals.videos_creator_count, count, count))
    }
    if (state.shown.isEmpty()) {
        item(key = "none") {
            StateMessage(
                stringResource(R.string.videos_no_match),
                stringResource(R.string.videos_clear_filters),
                actionLabel = stringResource(com.stashista.core.ui.R.string.filter_clear_all),
                onAction = vm::clearCreatorFilters,
            )
        }
    }
    creatorRows(state.shown, nav::openCreator)
}

/** Why something could not be opened, as a short message. */
@Composable
internal fun ProblemToast(problem: Failure?, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val text = problem?.let { failureText(it) }
    ToastHost(remember(text) { text?.let { ToastMessage(it) } }, onDone, modifier)
}
