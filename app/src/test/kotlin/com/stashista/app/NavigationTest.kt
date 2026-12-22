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
import androidx.navigation.toRoute
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.SettingsGroup
import org.junit.Assert.assertNotNull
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
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Nothing saved yet.").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Products").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Nothing saved yet").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Settings").performClick()
        rule.onNodeWithText("Your nest").assertExists()
        back()
        rule.waitForIdle()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Nothing saved yet.").fetchSemanticsNodes().isNotEmpty() }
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

/** P2-17: every AppNavigator call that has a page goes to that page (PROGRESS "For P2-17"). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class NavigatorRoutesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var controller: androidx.navigation.NavHostController
    private lateinit var nav: ControllerNavigator

    private fun start() {
        val services = FakeAppServices()
        rule.setContent {
            StashistaTheme {
                controller = rememberNavController()
                nav = ControllerNavigator(controller)
                NavHost(controller, HomeRoute, enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None }) {
                    composable<HomeRoute> { Text("home") }
                    composable<com.stashista.feature.settings.SettingsRoute> { Text("settings ${it.toRoute<com.stashista.feature.settings.SettingsRoute>().personal}") }
                    composable<FoldersRoute> { Text("folders tab") }
                    composable<com.stashista.feature.folders.FolderPageRoute> { Text("folder ${it.toRoute<com.stashista.feature.folders.FolderPageRoute>().path}") }
                    composable<com.stashista.feature.videos.VideosRoute> { Text("creators ${it.toRoute<com.stashista.feature.videos.VideosRoute>().creatorsApp}") }
                    composable<com.stashista.feature.videos.VideoCreatorRoute> { Text("creator ${it.toRoute<com.stashista.feature.videos.VideoCreatorRoute>().creatorId}") }
                    composable<com.stashista.feature.browser.BrowserRoute> { Text("browser ${it.toRoute<com.stashista.feature.browser.BrowserRoute>().url}") }
                }
            }
        }
        assertNotNull(services)
    }

    private fun go(call: () -> Unit, shown: String) {
        rule.runOnUiThread(call)
        rule.waitUntil(5_000) { rule.onAllNodesWithText(shown).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun foldersCreatorsBrowserAndPersonalDetailsHavePages() {
        start()
        go({ nav.openFolders(FolderSourceRef.Library, "Cooking/Soup") }, "folder Cooking/Soup")
        go({ nav.openFolders(FolderSourceRef.Library, null) }, "folders tab")
        go({ nav.openCreators("instagram") }, "creators instagram")
        go({ nav.openCreator("instagram:ana") }, "creator instagram:ana")
        go({ nav.openBrowser("https://example.org/") }, "browser https://example.org/")
        go({ nav.openSettings(SettingsGroup.PERSONAL_DETAILS) }, "settings true")
    }
}
