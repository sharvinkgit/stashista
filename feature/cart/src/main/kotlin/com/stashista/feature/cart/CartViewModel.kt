package com.stashista.feature.cart

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.CartState
import com.stashista.core.model.Load
import com.stashista.core.model.LinkItem
import com.stashista.core.model.OpenWith
import com.stashista.core.ui.asLoad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal interface CartActions : LinkOps {
    fun markOrdered(ids: Set<Long>)
    fun openShop(url: String)
}

/** The cart over [AppServices] only. The total is worked out on Dispatchers.Default. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class CartViewModel(services: AppServices, saved: SavedStateHandle = SavedStateHandle()) :
    LinkOpsViewModel(services, saved), CartActions {
    private val reload = MutableStateFlow(0)

    val state: StateFlow<CartState> = reload
        .flatMapLatest { services.links.observeCart().asLoad() }
        .map { load -> if (load is Load.Ready) cartState(load.value) else CartState(items = load) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CartState())

    override fun retry() { reload.value++ }
    override fun markOrdered(ids: Set<Long>) = launchSafely { services.links.markOrdered(ids) }
    override fun openShop(url: String) { check(services.opener.open(url, OpenWith.AUTO)) }
}

internal fun CartState.list(): List<LinkItem>? = (items as? Load.Ready)?.value
