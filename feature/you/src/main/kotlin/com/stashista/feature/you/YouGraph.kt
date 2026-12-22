package com.stashista.feature.you

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import kotlinx.serialization.Serializable

/** The Profile page; Edit profile opens inside it. `AppNavigator.openProfilePage`. */
@Serializable
data object YouRoute

/** `AppNavigator.openFavourites`. */
@Serializable
data object FavouritesRoute

/** `AppNavigator.openRemoved`. */
@Serializable
data object RemovedRoute

fun NavGraphBuilder.youGraph(services: AppServices, nav: AppNavigator) {
    composable<YouRoute> { ProfileScreen(services, nav) }
    composable<FavouritesRoute> { FavouritesScreen(services, nav) }
    composable<RemovedRoute> { RemovedScreen(services, nav) }
}
