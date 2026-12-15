package com.stashista.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppSettings
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.feature.folders.FoldersRoute
import com.stashista.feature.home.HomeRoute
import com.stashista.feature.products.ProductsRoute
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class NavigationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun back() = rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

    @Test fun tabsSwitchAndBackGoesHome() {
        rule.setContent { StashistaApp(FakeAppServices(), AppSettings(reduceMotion = true)) }
        rule.onNodeWithText("Your latest saves will show up here.").assertExists()
        rule.onNodeWithText("Products").performClick()
        rule.onNodeWithText("Products you save will show up here.").assertExists()
        rule.onNodeWithText("Settings").performClick()
        rule.onNodeWithText("Settings will show up here.").assertExists()
        back()
        rule.waitForIdle()
        rule.onNodeWithText("Your latest saves will show up here.").assertExists()
    }

    @Test fun eachTabKeepsItsState() {
        rule.setContent {
            StashistaTheme {
                val nav = rememberNavController()
                NavHost(nav, HomeRoute, enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None }) {
                    composable<HomeRoute> { Button({ nav.switchTab(ProductsRoute) }) { Text("go products") } }
                    composable<ProductsRoute> {
                        Column {
                            var count by rememberSaveable { mutableIntStateOf(0) }
                            Text("count $count")
                            Button({ count++ }) { Text("plus") }
                            Button({ nav.switchTab(FoldersRoute) }) { Text("go folders") }
                        }
                    }
                    composable<FoldersRoute> { Button({ nav.switchTab(ProductsRoute) }) { Text("go products again") } }
                }
            }
        }
        rule.onNodeWithText("go products").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("plus").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("plus").performClick()
        rule.onNodeWithText("plus").performClick()
        rule.onNodeWithText("go folders").performClick()
        rule.onNodeWithText("go products again").performClick()
        rule.onNodeWithText("count 2").assertExists()
    }
}
