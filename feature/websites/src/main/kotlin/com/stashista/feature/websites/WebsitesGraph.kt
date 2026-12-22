package com.stashista.feature.websites

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import kotlinx.serialization.Serializable

@Serializable
data object WebsitesRoute

/** The Others tab; the route keeps its old name until T5-25. */
fun NavGraphBuilder.websitesGraph(services: AppServices, nav: AppNavigator) {
    composable<WebsitesRoute> { WebsitesScreen(services, nav, it.savedStateHandle) }
}
