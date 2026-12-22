package com.stashista.feature.home

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

fun NavGraphBuilder.homeGraph(services: AppServices, nav: AppNavigator) {
    composable<HomeRoute> { HomeScreen(services, nav, it.savedStateHandle) }
}
