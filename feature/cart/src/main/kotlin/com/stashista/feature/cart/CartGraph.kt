package com.stashista.feature.cart

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import kotlinx.serialization.Serializable

@Serializable
data object CartRoute

@Serializable
data object OrdersRoute

fun NavGraphBuilder.cartGraph(services: AppServices, nav: AppNavigator) {
    composable<CartRoute> { CartScreen(services, nav) }
    composable<OrdersRoute> { OrdersScreen(services, nav) }
}
