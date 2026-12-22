package com.stashista.feature.you

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Outcome
import com.stashista.core.model.RemovedLink
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.Shelves
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The numbers on the Profile page. */
internal data class Counts(val favourites: Int = 0, val unwatched: Int = 0, val cart: Int = 0)

internal fun countsOf(links: List<LinkItem>) = Counts(
    favourites = links.count { it.favourite && Shelves.of(it) != null },
    unwatched = links.count { it.seenAt == null && Shelves.of(it) == Shelf.VIDEOS },
    cart = links.count { it.inCart },
)

/** Favourites by kind, in the order of [Shelf]; a kind without any is left out. Ordered products are in no list. */
internal fun favouritesOf(links: List<LinkItem>): Map<Shelf, List<LinkItem>> {
    val byShelf = links.filter { it.favourite }.groupBy { Shelves.of(it) }
    return Shelf.entries.mapNotNull { shelf -> byShelf[shelf]?.let { shelf to it } }.toMap()
}

/** For the Profile page, Favourites and Recently removed. The lists are null until first read. */
internal class YouViewModel(private val services: AppServices) : ViewModel() {
    val problem = MutableStateFlow<Failure?>(null)
    val broughtBack = MutableStateFlow(false)

    private fun <T> Flow<T>.held(): StateFlow<T?> =
        map<T, T?> { it }.flowOn(Dispatchers.Default)
            .catch { problem.value = Failure.STORAGE }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val counts = services.links.observeAll().map(::countsOf).held()
    val favourites = services.links.observeAll().map(::favouritesOf).held()
    val removed: StateFlow<List<RemovedLink>?> = services.links.observeRemoved().held()

    fun open(link: LinkItem) = launchSafely {
        val outcome = services.opener.openItem(link)
        if (outcome is Outcome.Failed) {
            problem.value = outcome.reason
        } else {
            services.links.setSeen(listOf(link.id), System.currentTimeMillis())
        }
    }

    fun favourite(link: LinkItem) = launchSafely { services.links.setFavourite(listOf(link.id), !link.favourite) }

    fun bringBack(id: Long) = launchSafely { if (services.links.restore(listOf(id)) > 0) broughtBack.value = true }

    /** For ever; null = everything in Recently removed. */
    fun purge(id: Long?) = launchSafely { services.links.purgeRemoved(id?.let(::listOf)) }

    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem.value = Failure.STORAGE
            }
        }
    }
}

@Composable
internal fun youViewModel(services: AppServices): YouViewModel =
    viewModel(factory = viewModelFactory { initializer { YouViewModel(services) } })
