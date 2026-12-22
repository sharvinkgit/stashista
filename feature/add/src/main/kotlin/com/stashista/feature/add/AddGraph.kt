package com.stashista.feature.add

import androidx.navigation.NavGraphBuilder
import kotlinx.serialization.Serializable

@Serializable
data object AddRoute

// Add and Edit are sheets (AddSheet, EditSheet), not pages: the graph registers nothing.
fun NavGraphBuilder.addGraph() {}
