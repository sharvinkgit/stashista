package com.stashista.feature.settings

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import kotlinx.serialization.Serializable

@Serializable
data object SettingsRoute

fun NavGraphBuilder.settingsGraph(services: AppServices, nav: AppNavigator) {
    composable<SettingsRoute> { SettingsScreen(services, nav) }
}
