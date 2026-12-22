package com.stashista.feature.products

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import kotlinx.serialization.Serializable

@Serializable
data object ProductsRoute

fun NavGraphBuilder.productsGraph(services: AppServices, nav: AppNavigator) {
    composable<ProductsRoute> { ProductsScreen(services, nav, it.savedStateHandle) }
}
