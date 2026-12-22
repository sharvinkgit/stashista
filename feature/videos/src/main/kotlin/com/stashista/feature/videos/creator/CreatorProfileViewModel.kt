package com.stashista.feature.videos.creator

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.Outcome
import com.stashista.core.ui.asLoad
import com.stashista.feature.videos.all.openVideo
import com.stashista.feature.videos.all.toggleFavourite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Stored data older than this is refreshed when the page opens (I10). */
internal const val PROFILE_STALE_MILLIS = 7L * 24 * 60 * 60 * 1000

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
