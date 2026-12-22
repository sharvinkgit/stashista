package com.stashista.feature.settings

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import kotlinx.serialization.Serializable

@Serializable
/** [personal] opens the personal-details page first, [howToSave] the How to save page (`AppNavigator.openHowToSave`), [backup] Keep a copy. */
data class SettingsRoute(val personal: Boolean = false, val howToSave: Boolean = false, val backup: Boolean = false)

/** [appLockReady]: :app passes true once it really locks and hides the app (T6-13); until then the two rows are not shown. */
fun NavGraphBuilder.settingsGraph(services: AppServices, nav: AppNavigator, appLockReady: Boolean = false) {
    composable<SettingsRoute> {
        val route = it.toRoute<SettingsRoute>()
        SettingsScreen(services, nav, route.personal, route.howToSave, route.backup, appLockReady)
    }
}
