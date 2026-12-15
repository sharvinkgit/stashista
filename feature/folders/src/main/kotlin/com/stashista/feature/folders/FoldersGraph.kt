package com.stashista.feature.folders

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.ui.EmptyState
import kotlinx.serialization.Serializable

@Serializable
data object FoldersRoute

/** shortcut: an empty-state page until this tab's real screen arrives (PLAN section 10), then it reads [services]. */
@Suppress("UNUSED_PARAMETER")
fun NavGraphBuilder.foldersGraph(services: AppServices, nav: AppNavigator) {
    composable<FoldersRoute> { EmptyState(title = "Nothing here yet", body = "Your folders will show up here.") }
}
