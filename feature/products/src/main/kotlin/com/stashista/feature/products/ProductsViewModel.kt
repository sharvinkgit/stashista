package com.stashista.feature.products

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Outcome
import com.stashista.core.model.shelf.Facet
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

internal const val TAB_ALL = 0
internal const val TAB_SHOP = 1
internal const val TAB_BRAND = 2
internal const val TAB_TAGS = 3
private const val TAB = "tab"

internal class ProductsViewModel(private val services: AppServices, private val saved: SavedStateHandle) : ViewModel() {
    val holder = ShelfHolder(services, Shelf.SHOPPING, saved, viewModelScope)
    val tab = saved.getStateFlow(TAB, TAB_ALL)

    private fun <T> Flow<T>.held(start: T) =
        catch { emit(start) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), start)

    /** Null until the library is read. */
    val shops = holder.groups(Facet.SHOP).map<_, List<com.stashista.core.model.shelf.Group>?> { it }.held(null)
    val brands = holder.groups(Facet.BRAND).held(emptyList())
    val tags = holder.groups(Facet.TAGS).held(emptyList())
    val prices = holder.prices.map<_, com.stashista.core.ui.shelf.PriceStops?> { it }.held(null)
    val cartCount = services.links.observeCart().map { it.size }.held(0)
    val waiting = services.pending.observeCount().held(0)

    val problem = MutableStateFlow<Failure?>(null)
    val dismissedNotice = MutableStateFlow<Long?>(null)

    fun setTab(tab: Int) {
        saved[TAB] = tab
    }

    /** Saves what is waiting and looks for missing prices. */
    fun refresh() {
        services.pipeline.processNow()
        services.prices.refresh()
    }

    fun open(link: LinkItem) = launchSafely {
        val outcome = services.opener.openItem(link)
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
