package com.stashista.feature.cart

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.ui.asLoad
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

internal interface OrdersActions : LinkOps

/** Orders, newest first (the repository sorts them). */
@OptIn(ExperimentalCoroutinesApi::class)
internal class OrdersViewModel(services: AppServices, saved: SavedStateHandle = SavedStateHandle()) :
    LinkOpsViewModel(services, saved), OrdersActions {
    private val reload = MutableStateFlow(0)

    val orders: StateFlow<Load<List<LinkItem>>> = reload
        .flatMapLatest { services.links.observeOrders().asLoad() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Load.Loading)

    override fun retry() { reload.value++ }
}
