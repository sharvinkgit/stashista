package com.stashista.feature.add

import androidx.navigation.NavGraphBuilder
import kotlinx.serialization.Serializable

@Serializable
data object AddRoute

// The screens come in later tasks; until then the graph registers nothing.
fun NavGraphBuilder.addGraph() {}
