package com.stashista.feature.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkItem
import com.stashista.core.model.OpenWith
import com.stashista.core.model.Outcome
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.ui.shelf.ShelfHolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val SAVED_SHELF = "shelf"

/** The three lists of Home, one [ShelfHolder] each. They share the search words. */
internal class HomeViewModel(
    private val services: AppServices,
    private val saved: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    val holders = Shelf.entries.associateWith { ShelfHolder(services, it, saved, viewModelScope) }
    val shelfName = saved.getStateFlow(SAVED_SHELF, Shelf.VIDEOS.name)

    val problem = MutableStateFlow<Failure?>(null)
    val dismissedNotice = MutableStateFlow<Long?>(null)

    private fun <T> Flow<T>.held(start: T) =
        catch { emit(start) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), start)

    val libraryEmpty = services.links.observeAll().map { it.isEmpty() }.held(false)
    val cartCount = services.links.observeCart().map { it.size }.held(0)
    val waiting = services.pending.observeCount().held(0)

    /** Filters and tag of the list being left are cleared. */
    fun show(next: Shelf) {
        val now = Shelf.valueOf(shelfName.value)
        if (next == now) return
        holders.getValue(now).switched()
        saved[SAVED_SHELF] = next.name
    }

    fun search(text: String) = holders.values.forEach { holder -> holder.update { it.copy(query = text) } }

    fun refresh(shelf: Shelf) {
        services.pipeline.processNow()
        if (shelf == Shelf.SHOPPING) services.prices.refresh()
    }

    fun open(link: LinkItem) = launchSafely {
        // shortcut: DefaultLinkOpener has no openItem yet, so web addresses go the old way; use openItem for all once it has.
        val outcome = if (link.url.startsWith("http")) {
            services.opener.open(link.url, OpenWith.AUTO)
        } else {
            services.opener.openItem(link)
        }
        if (outcome is Outcome.Failed) {
            problem.value = outcome.reason
        } else {
            services.links.setSeen(listOf(link.id), System.currentTimeMillis())
        }
    }

    fun favourite(link: LinkItem) = launchSafely { services.links.setFavourite(listOf(link.id), !link.favourite) }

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
