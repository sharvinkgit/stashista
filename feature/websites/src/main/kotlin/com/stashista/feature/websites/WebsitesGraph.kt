package com.stashista.feature.websites

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import kotlinx.serialization.Serializable

@Serializable
data object WebsitesRoute

/** The Websites tab needs no navigation: opening a link goes through [AppServices.opener]. */
@Suppress("UNUSED_PARAMETER")
fun NavGraphBuilder.websitesGraph(services: AppServices, nav: AppNavigator) {
    composable<WebsitesRoute> { WebsitesScreen(services) }
}
