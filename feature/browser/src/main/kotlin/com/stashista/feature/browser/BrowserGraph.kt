package com.stashista.feature.browser

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import kotlinx.serialization.Serializable

/** [url] must pass `UrlSafety`, or the start page opens instead. */
@Serializable
data class BrowserRoute(val url: String? = null, val showHistory: Boolean = false)

fun NavGraphBuilder.browserGraph(services: AppServices, nav: AppNavigator) {
    composable<BrowserRoute> { entry ->
        val route = entry.toRoute<BrowserRoute>()
        BrowserScreen(services, nav, route.url, route.showHistory)
    }
}
