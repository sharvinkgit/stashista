package com.stashista.app

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.ContentTransform
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.stashista.core.designsystem.Motion
import androidx.compose.foundation.shape.RoundedCornerShape
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.AppSettings
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.GridDensity
import com.stashista.core.model.MainTab
import com.stashista.core.model.SettingsGroup
import com.stashista.core.model.ThemeMode
import com.stashista.core.ui.LocalAppServices
import coil3.ImageLoader
import com.stashista.core.ui.LocalLinkImageLoader
import com.stashista.feature.browser.BrowserRoute
import com.stashista.feature.browser.browserGraph
import com.stashista.feature.cart.CartRoute
import com.stashista.feature.cart.OrdersRoute
import com.stashista.feature.cart.cartGraph
import com.stashista.feature.folders.CreatorRoute
import com.stashista.feature.folders.CreatorsRoute
import com.stashista.feature.folders.FolderPageRoute
import com.stashista.feature.folders.FoldersRoute
import com.stashista.feature.folders.foldersGraph
import com.stashista.feature.home.HomeRoute
import com.stashista.feature.home.homeGraph
import com.stashista.feature.products.ProductsRoute
import com.stashista.feature.products.productsGraph
import com.stashista.feature.settings.SettingsRoute
import com.stashista.feature.settings.settingsGraph
import com.stashista.feature.websites.WebsitesRoute
import com.stashista.feature.websites.websitesGraph

/** One entry of the bottom bar. [route] is the typed route object the tab's graph registers. */
internal class TabSpec(val tab: MainTab, val route: Any, val label: String, val icon: ImageVector)

internal val Tabs by lazy {
    listOf(
        TabSpec(MainTab.HOME, HomeRoute, "Home", StashistaIcons.Home),
        TabSpec(MainTab.PRODUCTS, ProductsRoute, "Products", StashistaIcons.Products),
        TabSpec(MainTab.WEBSITES, WebsitesRoute, "Websites", StashistaIcons.Websites),
        TabSpec(MainTab.FOLDERS, FoldersRoute, "Folders", StashistaIcons.Folder),
        TabSpec(MainTab.SETTINGS, SettingsRoute(), "Settings", StashistaIcons.Settings),
    )
}

/** Goes to a tab and brings back what it showed when it was left (scroll, open sections). Home stays under every tab. */
internal fun NavController.switchTab(route: Any) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun StashistaApp(
    services: AppServices,
    settings: AppSettings,
    imageLoader: ImageLoader? = null,
    /** Called with the function that opens a link in the in-app browser while the screen is up, and with null when it leaves. */
    setBrowserOpener: (((String) -> Boolean)?) -> Unit = {},
) {
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val activity = LocalActivity.current as? ComponentActivity
    // Bar icons follow the in-app mode, which can differ from the phone's.
    DisposableEffect(activity, dark) {
        val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
        activity?.enableEdgeToEdge(style, style)
        onDispose {}
    }
    StashistaTheme(
        darkTheme = dark,
        paletteId = settings.paletteId,
        accent = settings.accent,
        reduceMotion = settings.reduceMotion,
        compactGrid = settings.gridDensity == GridDensity.COMPACT,
    ) {
        CompositionLocalProvider(LocalAppServices provides services, LocalLinkImageLoader provides imageLoader) {
            AppScaffold(services, setBrowserOpener)
        }
    }
}

@Composable
private fun AppScaffold(services: AppServices, setBrowserOpener: (((String) -> Boolean)?) -> Unit) {
    val controller = rememberNavController()
    val navigator = remember(controller) { ControllerNavigator(controller) }
    DisposableEffect(controller) {
        setBrowserOpener { url -> controller.navigate(BrowserRoute(url)) { launchSingleTop = true }; true }
        onDispose { setBrowserOpener(null) }
    }
    val entry by controller.currentBackStackEntryAsState()
    val destination = entry?.destination
    val onTab = destination == null || Tabs.any { destination.hasRoute(it.route::class) }
    // An inner page that is the only thing left goes Home instead of closing the app (PARITY F21).
    BackHandler(enabled = !onTab && controller.previousBackStackEntry == null) { navigator.back() }
    val change: ContentTransform = Motion.tab()
    Scaffold(
        containerColor = StashistaTheme.colors.background,
        bottomBar = {
            if (onTab) BottomBar(selected = Tabs.firstOrNull { destination?.hasRoute(it.route::class) == true }?.tab, onSelect = navigator::openTab)
        },
    ) { padding ->
        NavHost(
            navController = controller,
            startDestination = HomeRoute,
            modifier = Modifier.padding(padding),
            enterTransition = { change.targetContentEnter },
            exitTransition = { change.initialContentExit },
            popEnterTransition = { change.targetContentEnter },
            popExitTransition = { change.initialContentExit },
        ) {
            homeGraph(services, navigator)
            productsGraph(services, navigator)
            websitesGraph(services, navigator)
            foldersGraph(services, navigator)
            settingsGraph(services, navigator)
            cartGraph(services, navigator)
            browserGraph(services, navigator)
        }
    }
}

/** shortcut: profile, share and edit-profile pages have no route yet (P3); their calls do nothing. Saved-profile folders likewise. */
internal class ControllerNavigator(private val controller: NavController) : AppNavigator {
    override fun back() {
        if (controller.previousBackStackEntry != null) controller.popBackStack() else openTab(MainTab.HOME)
    }
    override fun openTab(tab: MainTab) = controller.switchTab(Tabs.first { it.tab == tab }.route)
    override fun openFolders(source: FolderSourceRef, path: String?) {
        if (source != FolderSourceRef.Library) return
        if (path == null) openTab(MainTab.FOLDERS) else controller.navigate(FolderPageRoute(path)) { launchSingleTop = true }
    }
    override fun openCreators(platform: String) = controller.navigate(CreatorsRoute(platform)) { launchSingleTop = true }
    override fun openCreator(creatorId: String) = controller.navigate(CreatorRoute(creatorId)) { launchSingleTop = true }
    override fun openCart() = controller.navigate(CartRoute) { launchSingleTop = true }
    override fun openOrders() = controller.navigate(OrdersRoute) { launchSingleTop = true }
    override fun openBrowser(url: String?, showHistory: Boolean) = controller.navigate(BrowserRoute(url, showHistory)) { launchSingleTop = true }
    override fun openProfiles(saved: Boolean) = Unit
    override fun editProfile(id: Long?) = Unit
    override fun openShare(ref: FolderSourceRef) = Unit
    override fun openSettings(group: SettingsGroup?) {
        // Only the personal-details page has its own place so far; every other group is the tab itself.
        if (group != SettingsGroup.PERSONAL_DETAILS) return openTab(MainTab.SETTINGS)
        controller.navigate(SettingsRoute(personal = true)) { launchSingleTop = true }
    }
}

/** Design B: a 60 by 32 dp tonal pill behind the icon of the selected tab (DESIGN.md section 5). */
@Composable
private fun BottomBar(selected: MainTab?, onSelect: (MainTab) -> Unit) {
    val colors = StashistaTheme.colors
    Row(
        Modifier.fillMaxWidth().background(colors.surface).windowInsetsPadding(WindowInsets.navigationBars).height(64.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        Tabs.forEach { spec -> TabCell(spec, spec.tab == selected) { onSelect(spec.tab) } }
    }
}

@Composable
private fun RowScope.TabCell(spec: TabSpec, selected: Boolean, onClick: () -> Unit) {
    val colors = StashistaTheme.colors
    val tint = if (selected) colors.onContainer else colors.text2
    Column(
        Modifier.weight(1f).height(64.dp).selectable(selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(width = 60.dp, height = 32.dp).clip(RoundedCornerShape(16.dp)).background(if (selected) colors.container else androidx.compose.ui.graphics.Color.Transparent),
            contentAlignment = Alignment.Center,
        ) { Icon(spec.icon, contentDescription = null, Modifier.size(24.dp), tint) }
        Text(spec.label, Modifier.padding(top = 2.dp), color = tint, style = MaterialTheme.typography.labelMedium)
    }
}
