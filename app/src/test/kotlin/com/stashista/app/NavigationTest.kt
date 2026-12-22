package com.stashista.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppSettings
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderSourceRefs
import com.stashista.core.model.MainTab
import com.stashista.core.model.SettingsGroup
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeSettingsRepository
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.ShelfFilter
import com.stashista.core.ui.shell.BarTab
import com.stashista.feature.browser.BrowserRoute
import com.stashista.feature.folders.FolderPageRoute
import com.stashista.feature.folders.FoldersRoute
import com.stashista.feature.home.HomeRoute
import com.stashista.feature.products.ProductsRoute
import com.stashista.feature.profiles.EditProfileRoute
import com.stashista.feature.profiles.ProfilesRoute
import com.stashista.feature.profiles.ShareRoute
import com.stashista.feature.profiles.SourceFoldersRoute
import com.stashista.feature.settings.SettingsRoute
import com.stashista.feature.videos.VideoCreatorRoute
import com.stashista.feature.videos.VideosRoute
import com.stashista.feature.you.YouRoute
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.stashista.feature.home.R as HomeR
import com.stashista.feature.products.R as ProductsR
import com.stashista.feature.videos.R as VideosR
import com.stashista.feature.websites.R as WebsitesR
import com.stashista.feature.you.R as YouR

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w400dp-h900dp")
class NavigationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun back() {
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun text(id: Int) = rule.activity.getString(id)

    private fun await(text: String) =
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    /** The bottom bar's cell; a page's own switch may use the same word higher up. */
    private fun bar(label: String): SemanticsNodeInteraction {
        val all = rule.onAllNodes(hasText(label) and isSelectable())
        val nodes = all.fetchSemanticsNodes()
        return all[nodes.indices.maxBy { nodes[it].positionInRoot.y }]
    }

    private fun tap(label: String, shows: Int) {
        bar(label).performClick()
        await(text(shows))
        bar(label).assertIsSelected()
    }

    private fun start(settings: AppSettings = AppSettings(reduceMotion = true)) {
        val services = FakeAppServices(settings = FakeSettingsRepository(settings))
        rule.setContent { StashistaApp(services, settings) }
    }

    @Test fun tabsSwitchAndBackGoesToTheStartTab() {
        start()
        await(text(HomeR.string.home_search))
        tap("Videos", VideosR.string.videos_search)
        tap("Others", WebsitesR.string.websites_search)
        tap("Shopping", ProductsR.string.products_search)
        back()
        await(text(HomeR.string.home_search))
        bar("Home").assertIsSelected()
    }

    @Test fun theChosenStartTabOpensFirst() {
        start(AppSettings(reduceMotion = true, startTab = MainTab.SHOPPING))
        await(text(ProductsR.string.products_search))
        tap("Home", HomeR.string.home_search)
        back()
        await(text(ProductsR.string.products_search))
    }

    @Test fun eachTabKeepsItsState() {
        start()
        tap("Videos", VideosR.string.videos_search)
        rule.onNodeWithText(text(VideosR.string.videos_search)).performTextInput("soup")
        tap("Others", WebsitesR.string.websites_search)
        bar("Videos").performClick()
        await("soup")
    }

    @Test fun addOpensOverThePageAndKeepsIt() {
        start()
        tap("Others", WebsitesR.string.websites_search)
        rule.onNodeWithText("Add").performClick()
        await(text(com.stashista.feature.add.R.string.add_paste))
        rule.onNodeWithText(text(WebsitesR.string.websites_search)).assertExists()
    }

    @Test fun aShelfFilterIsCarriedToItsTabAndTheOtherTabsStayRight() {
        start()
        await(text(HomeR.string.home_search))
        rule.onNodeWithContentDescription("Your profile").performClick()
        await(text(YouR.string.you_unwatched))
        rule.onNodeWithText(text(YouR.string.you_unwatched)).performScrollTo().performClick()
        await(text(VideosR.string.videos_search))
        bar("Videos").assertIsSelected()
        rule.onNode(hasText(text(VideosR.string.videos_unwatched)) and isSelectable()).assertIsSelected()
        // Profile was a page on Home: it is gone, not brought back with the Home tab.
        tap("Home", HomeR.string.home_search)
    }

    @Test fun firstStartComesBeforeTheTabs() {
        val first = mutableStateOf<Boolean?>(null)
        rule.setContent {
            StashistaApp(FakeAppServices(), AppSettings(reduceMotion = true), firstStart = first.value, onFirstStartDone = { first.value = false })
        }
        rule.onNodeWithText("Shopping").assertDoesNotExist()
        rule.runOnIdle { first.value = true }
        await(text(YouR.string.you_later))
        rule.onNodeWithText("Shopping").assertDoesNotExist()
        rule.onNodeWithText(text(YouR.string.you_later)).performScrollTo().performClick()
        await(text(HomeR.string.home_search))
    }
}

/** P2-17: every AppNavigator call that has a page goes to that page (PROGRESS "For P2-17"). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class NavigatorRoutesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var controller: androidx.navigation.NavHostController
    private lateinit var nav: ControllerNavigator
    private val said = mutableListOf<String>()

    private fun start(from: BarTab = BarTab.HOME) {
        rule.setContent {
            StashistaTheme {
                controller = rememberNavController()
                nav = ControllerNavigator(controller, from, onAdd = { said += "add $it" }, onEdit = { said += "edit $it" })
                NavHost(controller, HomeRoute, enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None }) {
                    composable<HomeRoute> {
                        val asked = it.savedStateHandle.getStateFlow<Any?>("shelf.open", null).collectAsState().value
                        Text("home ${asked != null}")
                    }
                    composable<VideosRoute> { Text("videos ${it.toRoute<VideosRoute>().creatorsApp}") }
                    composable<ProductsRoute> { Text("shopping") }
                    composable<YouRoute> { Text("profile") }
                    composable<SettingsRoute> { it.toRoute<SettingsRoute>().let { r -> Text("settings ${r.personal} ${r.howToSave}") } }
                    composable<FoldersRoute> { Text("folders") }
                    composable<FolderPageRoute> { Text("folder ${it.toRoute<FolderPageRoute>().path}") }
                    composable<VideoCreatorRoute> { Text("creator ${it.toRoute<VideoCreatorRoute>().creatorId}") }
                    composable<ProfilesRoute> { Text("collections ${it.toRoute<ProfilesRoute>().saved}") }
                    composable<EditProfileRoute> { Text("edit collection ${it.toRoute<EditProfileRoute>().id}") }
                    composable<ShareRoute> { Text("share ${it.toRoute<ShareRoute>().ref}") }
                    composable<SourceFoldersRoute> { Text("source ${it.toRoute<SourceFoldersRoute>().ref}") }
                    composable<BrowserRoute> { Text("browser ${it.toRoute<BrowserRoute>().url}") }
                }
            }
        }
    }

    private fun go(call: () -> Unit, shown: String) {
        rule.runOnUiThread(call)
        rule.waitUntil(5_000) { rule.onAllNodesWithText(shown).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun everyPageHasARoute() {
        start()
        go({ nav.openProfilePage() }, "profile")
        go({ nav.openFolders(FolderSourceRef.Library, "Cooking/Soup") }, "folder Cooking/Soup")
        go({ nav.openFolders(FolderSourceRef.Library, null) }, "folders")
        go({ nav.openCreators("instagram") }, "videos instagram")
        go({ nav.openCreator("instagram:ana") }, "creator instagram:ana")
        go({ nav.openBrowser("https://example.org/") }, "browser https://example.org/")
        go({ nav.openSettings(SettingsGroup.PERSONAL_DETAILS) }, "settings true false")
        go({ nav.openHowToSave() }, "settings false true")
        go({ nav.openTab(MainTab.PRODUCTS) }, "shopping")
        go({ nav.openProfiles(saved = true) }, "collections true")
        go({ nav.editProfile(4) }, "edit collection 4")
        go({ nav.openShare(FolderSourceRef.Library) }, "share ${FolderSourceRefs.encode(FolderSourceRef.Library)}")
        val mine = FolderSourceRef.MyProfile(2)
        go({ nav.openFolders(mine) }, "source ${FolderSourceRefs.encode(mine)}")
        rule.runOnUiThread {
            nav.openAdd("x")
            nav.editItem(3)
        }
        assertEquals(listOf("add x", "edit 3"), said)
    }

    @Test fun backFromAnInnerPageWithNothingBehindGoesHome_f21() {
        start()
        rule.runOnUiThread { controller.navigate(FolderPageRoute("Cooking")) { popUpTo(HomeRoute) { inclusive = true } } }
        go({}, "folder Cooking")
        go({ nav.back() }, "home false")
    }

    @Test fun aListAskedForFromHomeShowsOnHomeAndFromElsewhereOnItsTab() {
        start()
        go({ nav.openShelf(Shelf.SHOPPING, ShelfFilter(query = "cup")) }, "home true")
        go({ nav.openProfilePage() }, "profile")
        go({ nav.openShelf(Shelf.SHOPPING, null, 7) }, "shopping")
    }
}
