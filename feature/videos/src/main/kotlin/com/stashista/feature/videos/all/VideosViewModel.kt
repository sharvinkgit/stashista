package com.stashista.feature.videos.all

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.ProcessingState
import com.stashista.core.model.StepRange
import com.stashista.core.model.shelf.Facet
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.ui.asLoad
import com.stashista.core.ui.shelf.ShelfHolder
import com.stashista.feature.videos.creator.CreatorSort
import com.stashista.feature.videos.creator.KeptFollowers
import com.stashista.feature.videos.creator.Person
import com.stashista.feature.videos.creator.filterPeople
import com.stashista.feature.videos.creator.followerScale
import com.stashista.feature.videos.creator.people
import com.stashista.feature.videos.creator.sortPeople
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal const val TAB_ALL = 0
internal const val TAB_APP = 1
internal const val TAB_CREATOR = 2
internal const val TAB_TAGS = 3

/** The creator list and its chips. [all] is every creator of a video, [shown] what sort and chips leave. */
internal data class CreatorsState(
    val all: List<Person> = emptyList(),
    val shown: List<Person> = emptyList(),
    val sort: CreatorSort = CreatorSort.SAVED,
    val app: String? = null,
    val range: StepRange? = null, // null = no creator has a follower count, so no chip
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class VideosViewModel(private val services: AppServices, private val saved: SavedStateHandle) : ViewModel() {
    val holder = ShelfHolder(services, Shelf.VIDEOS, saved, viewModelScope)

    // The route argument of `openCreators` is only the starting value.
    private val startApp: String? = saved["creatorsApp"]
    val tab: StateFlow<Int> = saved.getStateFlow(TAB, if (startApp == null) TAB_ALL else TAB_CREATOR)

    private val tagGroupsFlow = holder.groups(Facet.TAGS)
    val tagGroups = tagGroupsFlow.stateIn(viewModelScope, WHILE_SHOWN, emptyList())
    val appGroups = holder.groups(Facet.APP).stateIn(viewModelScope, WHILE_SHOWN, emptyList())

    private val sort = MutableStateFlow(CreatorSort.entries.find { it.name == saved.get<String>(SORT) } ?: CreatorSort.SAVED)
    private val app = MutableStateFlow(if (saved.contains(APP)) saved.get<String>(APP) else startApp)
    private val kept = MutableStateFlow(KeptFollowers.from(saved))
    private val tries = MutableStateFlow(0)

    private val everyone = tries.flatMapLatest {
        combine(services.links.observeAll(), services.creators.observeAll(), ::people).flowOn(Dispatchers.Default).asLoad()
    }

    val creators: StateFlow<Load<CreatorsState>> = combine(everyone, sort, app, kept) { load, order, chosenApp, followers ->
        when (load) {
            is Load.Ready -> {
                val all = load.value
                val scale = followerScale(all)
                val range = scale?.let { followers?.on(it.stops) ?: it }
                Load.Ready(CreatorsState(all, sortPeople(filterPeople(all, chosenApp, range), order), order, chosenApp, range))
            }
            is Load.Failed -> load
            Load.Loading -> Load.Loading
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, WHILE_SHOWN, Load.Loading)

    val processing: StateFlow<ProcessingState> = services.pipeline.state
    val waiting = services.pending.observeCount().catch { emit(0) }.stateIn(viewModelScope, WHILE_SHOWN, 0)

    private val dismissed = MutableStateFlow<Long?>(null)
    val notice = combine(services.pipeline.state, dismissed) { state, gone -> state.notice?.takeIf { it.id != gone } }
        .stateIn(viewModelScope, WHILE_SHOWN, null)

    private var refreshed = false

    fun setTab(tab: Int) {
        saved[TAB] = tab
    }

    /** Photos and follower counts fill in behind the scenes: throttled by the service, never AI. */
    fun creatorsShown() {
        if (!refreshed) services.creatorService.refreshSoon(null)
        refreshed = true
    }

    fun setSort(value: CreatorSort) {
        sort.value = value
        saved[SORT] = value.name
    }

    fun setApp(value: String?) {
        app.value = value
        saved[APP] = value
    }

    fun setRange(range: StepRange?) {
        kept.value = range?.takeUnless { it.isFull }?.let(KeptFollowers::of)
        KeptFollowers.keep(saved, kept.value)
    }

    fun clearCreatorFilters() {
        setApp(null)
        setRange(null)
    }

    fun retry() {
        holder.retry()
        tries.value++
    }

    fun refresh() {
        services.pipeline.processNow()
    }

    fun noticeShown() {
        dismissed.value = services.pipeline.state.value.notice?.id
    }

    val problem = MutableStateFlow<Failure?>(null)

    fun open(link: LinkItem) {
        problem.value = openVideo(services, link)
    }

    fun problemShown() {
        problem.value = null
    }

    fun favourite(link: LinkItem) = toggleFavourite(services, link)

    private companion object {
        val WHILE_SHOWN = SharingStarted.WhileSubscribed(5_000)
        const val TAB = "tab"
        const val SORT = "creatorSort"
        const val APP = "creatorApp"
    }
}
