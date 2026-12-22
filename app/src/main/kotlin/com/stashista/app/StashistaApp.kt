package com.stashista.app

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.ContentTransform
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import coil3.ImageLoader
import com.stashista.core.designsystem.Motion
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.AppSettings
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderSourceRefs
import com.stashista.core.model.MainTab
import com.stashista.core.model.SettingsGroup
import com.stashista.core.model.ThemeMode
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.ShelfFilter
import com.stashista.core.ui.LocalAppServices
import com.stashista.core.ui.LocalAskBeforeRemoving
import com.stashista.core.ui.LocalLinkImageLoader
import com.stashista.core.ui.avatar.LocalPhotosDir
import com.stashista.core.ui.shelf.ShelfRequest
import com.stashista.core.ui.shelf.askShelf
import com.stashista.core.ui.shelf.askTop
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.BarTab
import com.stashista.core.ui.shell.BottomBar
import com.stashista.core.ui.shell.ToastHost
import com.stashista.feature.add.AddSheet
import com.stashista.feature.add.EditSheet
import com.stashista.feature.browser.BrowserRoute
import com.stashista.feature.browser.browserGraph
import com.stashista.feature.cart.CartRoute
import com.stashista.feature.cart.OrdersRoute
import com.stashista.feature.cart.cartGraph
import com.stashista.feature.folders.FolderPageRoute
import com.stashista.feature.folders.FoldersRoute
import com.stashista.feature.folders.foldersGraph
import com.stashista.feature.home.HomeRoute
import com.stashista.feature.home.homeGraph
import com.stashista.feature.products.ProductsRoute
import com.stashista.feature.products.productsGraph
import com.stashista.feature.profiles.EditProfileRoute
import com.stashista.feature.profiles.ProfilesRoute
import com.stashista.feature.profiles.ShareRoute
import com.stashista.feature.profiles.SourceFoldersRoute
import com.stashista.feature.profiles.profilesGraph
import com.stashista.feature.settings.SettingsRoute
import com.stashista.feature.settings.settingsGraph
import com.stashista.feature.videos.VideoCreatorRoute
import com.stashista.feature.videos.VideosRoute
import com.stashista.feature.videos.videosGraph
import com.stashista.feature.websites.WebsitesRoute
import com.stashista.feature.websites.websitesGraph
import com.stashista.feature.you.FavouritesRoute
import com.stashista.feature.you.FirstStartScreen
import com.stashista.feature.you.RemovedRoute
import com.stashista.feature.you.YouRoute
import com.stashista.feature.you.youGraph
import java.io.File

/** The route of each tab. Anything else is a page on top of a tab, without the bottom bar. */
private fun tabRoute(tab: BarTab): Any = when (tab) {
    BarTab.HOME -> HomeRoute
    BarTab.VIDEOS -> VideosRoute()
    BarTab.OTHERS -> WebsitesRoute
    BarTab.SHOPPING -> ProductsRoute
}

private fun NavDestination.tab(): BarTab? = BarTab.entries.firstOrNull { hasRoute(tabRoute(it)::class) }

/** The tab a [MainTab] stands for; null for the old tabs that are pages now. */
private fun MainTab.bar(): BarTab? = when (this) {
    MainTab.HOME -> BarTab.HOME
    MainTab.VIDEOS -> BarTab.VIDEOS
    MainTab.OTHERS, MainTab.WEBSITES -> BarTab.OTHERS
    MainTab.SHOPPING, MainTab.PRODUCTS -> BarTab.SHOPPING
    MainTab.FOLDERS, MainTab.SETTINGS -> null
}

/** Pages that lie on the current tab go first, so that each tab keeps its own list and nothing else. */
private fun NavController.leavePages() {
    while (currentDestination?.tab() == null && popBackStack()) Unit
}

/** Goes to a tab and brings back what it showed when it was left (scroll, filters). The start tab stays under every tab. */
internal fun NavController.switchTab(route: Any) {
    leavePages()
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** The in-app mode, which can differ from the phone's. */
@Composable
internal fun AppSettings.isDark(): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun StashistaApp(
    services: AppServices,
    settings: AppSettings,
    imageLoader: ImageLoader? = null,
    /** True = the first-start page comes before the tabs; null = not known yet, so nothing is drawn. */
    firstStart: Boolean? = false,
    onFirstStartDone: () -> Unit = {},
    photosDir: File? = null,
    /** What other apps sent; null in tests that send nothing. */
    incoming: IncomingBox? = null,
    /** Null in tests of the pages. */
    appLock: AppLock? = null,
    /** Called with the function that opens a link in the in-app browser while the screen is up, and with null when it leaves. */
    setBrowserOpener: (((String) -> Boolean)?) -> Unit = {},
) {
    val dark = settings.isDark()
    val activity = LocalActivity.current as? ComponentActivity
    // Bar icons follow the in-app mode, which can differ from the phone's.
    DisposableEffect(activity, dark) {
        val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
        activity?.enableEdgeToEdge(style, style)
        onDispose {}
    }
    StashistaTheme(
        darkTheme = dark,
        textScale = settings.textScale,
        itemsPerRow = settings.itemsPerRow,
        reduceMotion = settings.reduceMotion,
    ) {
        CompositionLocalProvider(
            LocalAppServices provides services,
            LocalLinkImageLoader provides imageLoader,
            LocalPhotosDir provides photosDir,
            LocalAskBeforeRemoving provides settings.askBeforeRemoving,
        ) {
            val pages: @Composable () -> Unit = {
                when (firstStart) {
                    null -> Unit
                    true -> Box(Modifier.fillMaxSize().background(StashistaTheme.colors.background).safeDrawingPadding()) {
                        FirstStartScreen(services, onFirstStartDone)
                    }
                    false -> AppScaffold(services, settings.startTab, incoming, setBrowserOpener)
                }
            }
            val waiting = incoming != null && (incoming.toast != null || incoming.page != null)
            if (appLock == null) pages() else AppLockGate(appLock, settings.appLock, waiting, pages)
        }
    }
}

@Composable
private fun AppScaffold(services: AppServices, startTab: MainTab, incoming: IncomingBox?, setBrowserOpener: (((String) -> Boolean)?) -> Unit) {
    val controller = rememberNavController()
    // Read once: the start of the graph must not move while the app is open.
    val start = rememberSaveable { startTab.bar() ?: BarTab.HOME }

    // Add and Edit lie over any page, outside the NavHost.
    var adding by rememberSaveable { mutableStateOf(false) }
    var addText by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }

    val navigator = remember(controller) {
        ControllerNavigator(
            controller,
            start,
            onAdd = { addText = it?.take(MAX_ADD_TEXT); adding = true },
            onEdit = { editing = it },
        )
    }
    DisposableEffect(controller) {
        setBrowserOpener { url -> controller.navigate(BrowserRoute(url)) { launchSingleTop = true }; true }
        onDispose { setBrowserOpener(null) }
    }
    val entry by controller.currentBackStackEntryAsState()
    val page = incoming?.page
    LaunchedEffect(page, entry != null) {
        if (page == null || entry == null) return@LaunchedEffect // no entry: the tabs are not built yet
        adding = false // what was typed stays for the next time
        editing = null
        controller.navigate(page)
        incoming.page = null
    }
    val destination = entry?.destination
    val selected = destination?.tab()
    val onTab = destination == null || selected != null
    // An inner page that is the only thing left goes to the start tab instead of closing the app (PARITY F21).
    BackHandler(enabled = !onTab && controller.previousBackStackEntry == null) { navigator.back() }
    val change: ContentTransform = Motion.tab()
    Scaffold(
        containerColor = StashistaTheme.colors.background,
        snackbarHost = { if (incoming != null) ToastHost(incoming.toast, { incoming.toast = null }, Modifier.padding(bottom = Spacing.s)) },
        bottomBar = {
            if (onTab) {
                BottomBar(
                    selected = selected ?: start,
                    onSelect = { tab ->
                        if (tab == selected) controller.currentBackStackEntry?.savedStateHandle?.askTop() else controller.switchTab(tabRoute(tab))
                    },
                    onAdd = { navigator.openAdd() },
                )
            }
        },
    ) { padding ->
        NavHost(
            navController = controller,
            startDestination = tabRoute(start),
            // Consumed, so that a page which pads for the status bar itself does not do it twice.
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            enterTransition = { change.targetContentEnter },
            exitTransition = { change.initialContentExit },
            popEnterTransition = { change.targetContentEnter },
            popExitTransition = { change.initialContentExit },
        ) {
            homeGraph(services, navigator)
            videosGraph(services, navigator)
            productsGraph(services, navigator)
            websitesGraph(services, navigator)
            foldersGraph(services, navigator)
            settingsGraph(services, navigator, appLockReady = true)
            youGraph(services, navigator)
            cartGraph(services, navigator)
            browserGraph(services, navigator)
            profilesGraph(services, navigator)
        }
    }
    if (adding) {
        AddSheet(services, navigator, addText) {
            adding = false
            addText = null
        }
    }
    editing?.let { id -> EditSheet(services, id) { editing = null } }
    if (incoming != null && incoming.extras > 0) {
        AppSheet(stringResource(R.string.flood_title), { incoming.answer(keep = true) }) { FloodQuestion(incoming.extras, incoming::answer) }
    }
}

private const val MAX_ADD_TEXT = 10_000

internal class ControllerNavigator(
    private val controller: NavController,
    private val start: BarTab = BarTab.HOME,
    private val onAdd: (String?) -> Unit = {},
    private val onEdit: (Long) -> Unit = {},
) : AppNavigator {
    private fun page(route: Any) = controller.navigate(route) { launchSingleTop = true }

    override fun back() {
        if (controller.previousBackStackEntry != null) controller.popBackStack() else controller.switchTab(tabRoute(start))
    }
    override fun openTab(tab: MainTab) {
        val bar = tab.bar()
        when {
            bar != null -> controller.switchTab(tabRoute(bar))
            tab == MainTab.SETTINGS -> openSettings()
            !controller.popBackStack<FoldersRoute>(inclusive = false) -> page(FoldersRoute)
        }
    }
    override fun openFolders(source: FolderSourceRef, path: String?) {
        if (source != FolderSourceRef.Library) return page(SourceFoldersRoute(FolderSourceRefs.encode(source), path))
        if (path == null) openTab(MainTab.FOLDERS) else page(FolderPageRoute(path))
    }
    override fun openCreators(platform: String) {
        controller.leavePages()
        // Not restored: the Videos tab opens fresh on Creator with this app.
        controller.navigate(VideosRoute(creatorsApp = platform)) {
            popUpTo(controller.graph.findStartDestination().id) {
                saveState = true
                inclusive = start == BarTab.VIDEOS
            }
            launchSingleTop = true
        }
    }
    override fun openCreator(creatorId: String) = page(VideoCreatorRoute(creatorId))
    override fun openCart() = page(CartRoute)
    override fun openOrders() = page(OrdersRoute)
    override fun openBrowser(url: String?, showHistory: Boolean) = page(BrowserRoute(url, showHistory))
    override fun openProfiles(saved: Boolean) = page(ProfilesRoute(saved))
    override fun editProfile(id: Long?) = page(EditProfileRoute(id))
    override fun openShare(ref: FolderSourceRef) = page(ShareRoute(FolderSourceRefs.encode(ref)))
    override fun openSettings(group: SettingsGroup?) = page(SettingsRoute(personal = group == SettingsGroup.PERSONAL_DETAILS, backup = group == SettingsGroup.BACKUP))
    override fun openAdd(text: String?) = onAdd(text)
    override fun editItem(id: Long) = onEdit(id)

    /** From Home the list shows on Home; from anywhere else on its own tab. */
    override fun openShelf(shelf: Shelf, filter: ShelfFilter?, glowId: Long?) {
        if (controller.currentDestination?.hasRoute<HomeRoute>() != true) {
            controller.switchTab(
                tabRoute(
                    when (shelf) {
                        Shelf.VIDEOS -> BarTab.VIDEOS
                        Shelf.SHOPPING -> BarTab.SHOPPING
                        Shelf.OTHERS -> BarTab.OTHERS
                    },
                ),
            )
        }
        controller.currentBackStackEntry?.savedStateHandle?.askShelf(ShelfRequest(shelf, filter, glowId))
    }
    override fun openProfilePage() = page(YouRoute)
    override fun openFavourites() = page(FavouritesRoute)
    override fun openRemoved() = page(RemovedRoute)
    override fun openHowToSave() = page(SettingsRoute(howToSave = true))
}
