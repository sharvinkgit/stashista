package com.stashista.feature.profiles

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import kotlinx.serialization.Serializable

/** My collections, or with [saved] the received ones. */
@Serializable
data class ProfilesRoute(val saved: Boolean = false)

/** Null = a new collection. */
@Serializable
data class EditProfileRoute(val id: Long? = null)

/** One collection or preview; `AppNavigator.openFolders` with anything but the library goes here. [ref] = FolderSourceRefs.encode. */
@Serializable
data class SourceFoldersRoute(val ref: String, val path: String? = null)

@Serializable
data class ShareRoute(val ref: String)

@Serializable
data class ImportLinkRoute(val payload: String)

/** [source] is a content:// address from :app. */
@Serializable
data class ImportFileRoute(val source: String)

fun NavGraphBuilder.profilesGraph(services: AppServices, nav: AppNavigator) {
    composable<ProfilesRoute> { CollectionsScreen(services, nav, it.toRoute<ProfilesRoute>().saved) }
    composable<EditProfileRoute> { EditCollectionScreen(services, nav, it.toRoute<EditProfileRoute>().id) }
    composable<SourceFoldersRoute> {
        val route = it.toRoute<SourceFoldersRoute>()
        SourceScreen(services, nav, route.ref, route.path)
    }
    composable<ShareRoute> { ShareScreen(services, nav, it.toRoute<ShareRoute>().ref) }
    composable<ImportLinkRoute> { ImportLinkScreen(services, nav, it.toRoute<ImportLinkRoute>().payload) }
    composable<ImportFileRoute> { ImportFileScreen(services, nav, it.toRoute<ImportFileRoute>().source) }
}
