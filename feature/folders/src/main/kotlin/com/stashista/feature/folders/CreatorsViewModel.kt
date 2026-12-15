package com.stashista.feature.folders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.CreatorRow
import com.stashista.core.model.CreatorSort
import com.stashista.core.model.CreatorsState
import com.stashista.core.model.Load
import com.stashista.core.model.RangeFilter
import com.stashista.core.model.StepRange
import com.stashista.core.ui.asLoad
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

private const val SEARCH_WAIT_MILLIS = 250L

/** What the screen shows: the shared [CreatorsState] plus how many creators the platform has before search and slider. */
internal data class CreatorsView(val state: CreatorsState, val total: Int = 0)

/** The creators of one platform. Only creators with saved links are listed (I06). */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
internal class CreatorsViewModel(private val services: AppServices, private val platform: String) : ViewModel() {
    private val typed = MutableStateFlow("")
    private val sort = MutableStateFlow(CreatorSort.FOLLOWERS)
    private val range = MutableStateFlow<StepRange?>(null)
    private val reload = MutableStateFlow(0)

    init {
        // Photos and follower counts fill in behind the scenes: throttled by the service, never AI.
        services.creatorService.refreshSoon(null)
    }

    private val all = reload.flatMapLatest {
        combine(services.creators.observeAll(), services.creators.observeSavedCounts()) { creators, counts ->
            creators.filter { it.platform.equals(platform, ignoreCase = true) }
                .map { CreatorRow(it, counts[it.id] ?: 0) }
                .filter { it.saved > 0 }
        }.asLoad()
    }

    val view: StateFlow<CreatorsView> = combine(all, typed.debounce { if (it.isBlank()) 0L else SEARCH_WAIT_MILLIS }, sort, range) { load, query, order, chosen ->
        when (load) {
            is Load.Ready -> {
                val rows = load.value
                val scale = followerScale(rows)
                val applied = chosen?.takeIf { scale != null }?.withStops(scale!!.stops)?.takeUnless { it.isFull }
                val shown = filterByFollowers(sortCreators(matchCreators(rows, query), order), applied)
                CreatorsView(
                    CreatorsState(platform, Load.Ready(shown), query, order, scale?.let { RangeFilter(applied ?: it) }),
                    total = rows.size,
                )
            }
            is Load.Loading -> CreatorsView(CreatorsState(platform, Load.Loading, query, order))
            is Load.Failed -> CreatorsView(CreatorsState(platform, load, query, order))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CreatorsView(CreatorsState(platform)))

    /** What the box shows right away; the list follows after the short wait. */
    val query: StateFlow<String> get() = typed

    fun setQuery(text: String) { typed.value = text }
    fun setSort(sort: CreatorSort) { this.sort.value = sort }
    fun setRange(range: StepRange?) { this.range.value = range?.takeUnless { it.isFull } }
    fun retry() { reload.value++ }
}
