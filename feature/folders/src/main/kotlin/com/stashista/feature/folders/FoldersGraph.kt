package com.stashista.feature.folders

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import kotlinx.serialization.Serializable

/** The Folders tab. */
@Serializable
data object FoldersRoute

/** One library folder; `AppNavigator.openFolders(Library, path)` goes here. */
@Serializable
data class FolderPageRoute(val path: String)

/** The creators of one platform; `AppNavigator.openCreators(platform)` goes here. */
@Serializable
data class CreatorsRoute(val platform: String)

/** One creator; `AppNavigator.openCreator(id)` goes here. */
@Serializable
data class CreatorRoute(val creatorId: String)

fun NavGraphBuilder.foldersGraph(services: AppServices, nav: AppNavigator) {
    composable<FoldersRoute> { FoldersScreen(services, nav) }
    composable<FolderPageRoute> { FolderPageScreen(services, nav, it.toRoute<FolderPageRoute>().path) }
    composable<CreatorsRoute> { CreatorsScreen(services, nav, it.toRoute<CreatorsRoute>().platform) }
    composable<CreatorRoute> { CreatorPageScreen(services, nav, it.toRoute<CreatorRoute>().creatorId) }
}
