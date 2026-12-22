package com.stashista.feature.you

import androidx.navigation.NavGraphBuilder
import kotlinx.serialization.Serializable

@Serializable
data object YouRoute

// The screens come in later tasks; until then the graph registers nothing.
fun NavGraphBuilder.youGraph() {}
