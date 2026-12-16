package com.stashista.feature.settings

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import kotlinx.serialization.Serializable

@Serializable
/** [personal] opens the personal-details page first (`AppNavigator.openSettings(PERSONAL_DETAILS)`). */
data class SettingsRoute(val personal: Boolean = false)

fun NavGraphBuilder.settingsGraph(services: AppServices, nav: AppNavigator) {
    composable<SettingsRoute> { SettingsScreen(services, nav, it.toRoute<SettingsRoute>().personal) }
}
