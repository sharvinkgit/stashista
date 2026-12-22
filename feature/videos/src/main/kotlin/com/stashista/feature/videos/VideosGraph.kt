package com.stashista.feature.videos

import androidx.navigation.NavGraphBuilder
import kotlinx.serialization.Serializable

@Serializable
data object VideosRoute

// The screens come in later tasks; until then the graph registers nothing.
fun NavGraphBuilder.videosGraph() {}
