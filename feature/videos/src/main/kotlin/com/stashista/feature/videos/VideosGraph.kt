package com.stashista.feature.videos

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.feature.videos.all.VideosScreen
import com.stashista.feature.videos.creator.CreatorProfileScreen
import kotlinx.serialization.Serializable

/** The Videos tab. [creatorsApp] opens it on Creator with that app chosen (`AppNavigator.openCreators`). */
@Serializable
data class VideosRoute(val creatorsApp: String? = null)

/** One creator; `AppNavigator.openCreator(id)` goes here. */
@Serializable
data class VideoCreatorRoute(val creatorId: String)

fun NavGraphBuilder.videosGraph(services: AppServices, nav: AppNavigator) {
    composable<VideosRoute> { VideosScreen(services, nav, it.savedStateHandle) }
    composable<VideoCreatorRoute> { CreatorProfileScreen(services, nav, it.toRoute<VideoCreatorRoute>().creatorId) }
}
