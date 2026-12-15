package com.stashista.feature.folders

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.stashista.core.model.StepScale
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
internal class CreatorsViewModel(
    private val services: AppServices,
    private val platform: String,
    private val saved: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    // Search, sort and slider survive a killed process (PLAN section 4.9); the slider is kept as values, not positions.
    private val typed = MutableStateFlow(saved.get<String>(Q) ?: "")
    private val sort = MutableStateFlow(saved.get<String>(SORT)?.let { n -> CreatorSort.entries.firstOrNull { it.name == n } } ?: CreatorSort.FOLLOWERS)
    private val range = MutableStateFlow<KeptFollowers?>(saved.get<Double>(LOW)?.let { lo ->
        saved.get<Double>(HIGH)?.let { hi -> KeptFollowers(lo, hi, saved.get<Boolean>(AT_END) == true) }
    })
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
                val applied = chosen?.takeIf { scale != null }?.on(scale!!.stops)?.takeUnless { it.isFull }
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

    fun setQuery(text: String) { typed.value = text; saved[Q] = text }
    fun setSort(sort: CreatorSort) { this.sort.value = sort; saved[SORT] = sort.name }
    fun setRange(range: StepRange?) {
        val kept = range?.takeUnless { it.isFull }?.let(KeptFollowers::of)
        this.range.value = kept
        saved[LOW] = kept?.low; saved[HIGH] = kept?.high; saved[AT_END] = kept?.highAtEnd
    }
    fun retry() { reload.value++ }
}

private const val Q = "q"
private const val SORT = "sort"
private const val LOW = "low"
private const val HIGH = "high"
private const val AT_END = "atEnd"

/** The slider handles as follower counts, so they survive a restart and a change of stops. */
internal data class KeptFollowers(val low: Double, val high: Double, val highAtEnd: Boolean) {
    fun on(stops: List<Double>): StepRange {
        val last = stops.lastIndex
        var l = StepScale.nearestIndex(stops, low)
        var h = if (highAtEnd) last else StepScale.nearestIndex(stops, high)
        if (l >= h) { if (h == last) l = h - 1 else h = l + 1 }
        return StepRange(stops, l, h)
    }

    companion object {
        fun of(r: StepRange) = KeptFollowers(r.stops[r.low], r.stops[r.high], r.high == r.stops.lastIndex)
    }
}
