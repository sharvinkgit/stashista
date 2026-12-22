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

fun NavGraphBuilder.foldersGraph(services: AppServices, nav: AppNavigator) {
    composable<FoldersRoute> { FoldersScreen(services, nav) }
    composable<FolderPageRoute> { FolderPageScreen(services, nav, it.toRoute<FolderPageRoute>().path) }
}
