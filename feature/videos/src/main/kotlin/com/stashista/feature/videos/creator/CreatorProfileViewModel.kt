package com.stashista.feature.videos.creator

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Creator
import com.stashista.core.model.CreatorMatch
import com.stashista.core.model.CreatorSite
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.MatchStrength
import com.stashista.core.model.Outcome
import com.stashista.core.ui.asLoad
import com.stashista.feature.videos.all.openVideo
import com.stashista.feature.videos.all.toggleFavourite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Stored data older than this is refreshed when the page opens (I10). */
internal const val PROFILE_STALE_MILLIS = 7L * 24 * 60 * 60 * 1000

/** What the page shows about the creators themselves. [others] can be joined: creators on apps this page does not have yet. */
internal data class CreatorExtras(
    val sites: List<CreatorSite> = emptyList(),
    val question: CreatorMatch? = null,
    val others: List<Creator> = emptyList(),
)

/** The open "Add website" sheet. */
internal data class AddSite(val busy: Boolean = false, val failure: Failure? = null)

@OptIn(ExperimentalCoroutinesApi::class)
internal class CreatorProfileViewModel(
    private val services: AppServices,
    private val creatorId: String,
    private val saved: SavedStateHandle,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val tries = MutableStateFlow(0)

    /** Ready(null): nobody by this id. */
    val person: StateFlow<Load<Person?>> = tries.flatMapLatest {
        combine(services.links.observeAll(), services.creators.observeAll()) { links, creators -> findPerson(links, creators, creatorId) }
            .flowOn(Dispatchers.Default).asLoad()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Load.Loading)

    val extras: StateFlow<CreatorExtras> = person.map { (it as? Load.Ready)?.value?.creators.orEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { mine -> if (mine.isEmpty()) flowOf(CreatorExtras()) else extrasOf(mine) }
        .catch {
            problem.value = Failure.STORAGE
            emit(CreatorExtras())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CreatorExtras())

    private fun extrasOf(mine: List<Creator>) = combine(
        services.creators.observeSites(mine.map { it.id }.toSet()),
        services.creators.observeOpenMatches(),
        services.creators.observeAll(),
    ) { sites, matches, all ->
        val ids = mine.map { it.id }.toSet()
        val platforms = mine.map { it.platform.lowercase() }.toSet()
        CreatorExtras(
            sites.distinctBy { it.domain.lowercase() },
            matches.filter { (it.a.id in ids || it.b.id in ids) && (it.a.personId == null || it.a.personId != it.b.personId) }
                .minByOrNull { if (it.strength == MatchStrength.STRONG) 0 else 1 },
            all.filter { it.id !in ids && it.platform.lowercase() !in platforms }.sortedBy { it.handle.lowercase() },
        )
    }

    val addSite = MutableStateFlow<AddSite?>(null)

    val topic: StateFlow<String?> = saved.getStateFlow(TOPIC, null)

    /** 0 all, 1 not watched, 2 favourites. */
    val tab: StateFlow<Int> = saved.getStateFlow(TAB, 0)

    val problem = MutableStateFlow<Failure?>(null)

    init {
        // A missing photo or count, or old data: ask the service, which is throttled and never uses AI.
        viewModelScope.launch {
            try {
                val person = findPerson(services.links.observeAll().first(), services.creators.observeAll().first(), creatorId)
                val old = person?.creators.orEmpty().filter {
                    it.avatarUrl.isNullOrBlank() || it.followers == null || now() - it.updatedAt > PROFILE_STALE_MILLIS
                }
                if (old.isNotEmpty()) services.creatorService.refreshSoon(old.map { it.id })
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The page itself shows a storage error.
            }
        }
    }

    fun setTopic(value: String?) {
        saved[TOPIC] = value
    }

    fun setTab(value: Int) {
        saved[TAB] = value
    }

    fun retry() {
        tries.value++
    }

    fun problemShown() {
        problem.value = null
    }

    fun openProfile(url: String) = check(services.opener.open(url))

    fun shareProfile(url: String, name: String) = check(services.opener.sharePlain(url, name))

    /** The repository remembers the answer, so the pair is not asked again. */
    fun answer(match: CreatorMatch, same: Boolean) = write {
        services.creators.answerMatch(match.a.id, match.b.id, same)
        if (same) services.creators.join(match.a.id, match.b.id)
    }

    fun join(mine: String, other: String) = write { services.creators.join(mine, other) }

    fun separate(id: String) = write { services.creators.separate(id) }

    fun removeSite(id: Long) = write { services.creators.deleteSite(id) }

    fun openAddSite() {
        addSite.value = AddSite()
    }

    fun closeAddSite() {
        addSite.value = null
    }

    /** The service checks the address; a refused one stays in the sheet with the reason. */
    fun addSite(creator: String, url: String) {
        if (addSite.value?.busy != false) return
        addSite.value = AddSite(busy = true)
        write {
            val outcome = services.creatorService.addSite(creator, url.trim())
            // Closed meanwhile: stay closed.
            if (addSite.value != null) addSite.value = (outcome as? Outcome.Failed)?.let { AddSite(failure = it.reason) }
        }
    }

    private fun write(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                addSite.value = null
                problem.value = Failure.STORAGE
            }
        }
    }

    fun open(link: LinkItem) {
        problem.value = openVideo(services, link)
    }

    fun favourite(link: LinkItem) = toggleFavourite(services, link)

    private fun check(outcome: Outcome<Unit>) {
        if (outcome is Outcome.Failed) problem.value = outcome.reason
    }

    private companion object {
        const val TOPIC = "topic"
        const val TAB = "tab"
    }
}
