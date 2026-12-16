package com.stashista.feature.settings

import android.content.res.Resources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.Load
import com.stashista.core.model.MainTab
import com.stashista.core.model.ThemeMode
import com.stashista.core.ui.ErrorState
import com.stashista.core.ui.failureText

@Composable
fun SettingsScreen(services: AppServices, nav: AppNavigator, startOnPersonal: Boolean = false) {
    val vm: SettingsViewModel = viewModel(factory = viewModelFactory { initializer { SettingsViewModel(services) } })
    val personalVm: PersonalDetailsViewModel =
        viewModel(factory = viewModelFactory { initializer { PersonalDetailsViewModel(services) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val details by personalVm.details.collectAsStateWithLifecycle()
    val problem by personalVm.problem.collectAsStateWithLifecycle()
    // Only "which page" is kept across a restart, never a draft of a personal detail.
    var personal by rememberSaveable { mutableStateOf(startOnPersonal) }
    var ai by rememberSaveable { mutableStateOf(false) }
    if (ai) {
        val aiVm: AiSettingsViewModel = viewModel(factory = viewModelFactory { initializer { AiSettingsViewModel(services, createSavedStateHandle()) } })
        val ui by aiVm.ui.collectAsStateWithLifecycle()
        val aiNotice by aiVm.notice.collectAsStateWithLifecycle()
        AiSettingsPage(ui, aiNotice, aiVm, onBack = { ai = false })
    } else if (personal) {
        PersonalDetailsPage(details, problem, personalVm, onBack = { personal = false })
    } else {
        SettingsContent(
            state, notice, vm,
            onCart = nav::openCart,
            onOrders = nav::openOrders,
            onFolders = { nav.openTab(MainTab.FOLDERS) },
            onPersonal = { personal = true },
            onHistory = { nav.openBrowser(null, showHistory = true) },
            onBrowser = { nav.openBrowser(null) },
            onAi = { ai = true },
        )
    }
}

/** The screen without its services, so tests and screenshots can feed it any state. */
@Composable
internal fun SettingsContent(
    state: SettingsState,
    notice: SettingsNotice?,
    actions: SettingsActions,
    onCart: () -> Unit,
    onOrders: () -> Unit,
    onFolders: () -> Unit,
    onPersonal: () -> Unit,
    onHistory: () -> Unit,
    onBrowser: () -> Unit,
    onAi: () -> Unit = {},
) {
    val colors = StashistaTheme.colors
    val resources = LocalContext.current.resources
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar.showSnackbar(noticeText(resources, notice))
            actions.noticeShown()
        }
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Text(
            stringResource(R.string.settings_title),
            Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.s).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall, color = colors.text,
        )
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screenEdge),
            verticalArrangement = Arrangement.spacedBy(Spacing.xl),
        ) {
            when (val stats = state.stats) {
                is Load.Failed -> ErrorState(stringResource(R.string.settings_error), stats.reason, actions::retry, Modifier.size(width = 400.dp, height = 220.dp))
                else -> StatsCard((stats as? Load.Ready)?.value ?: LibraryStats())
            }
            val stats = (state.stats as? Load.Ready)?.value ?: LibraryStats()

            Section(R.string.settings_shortcuts) {
                SettingRow(
                    R.string.settings_cart, StashistaIcons.Cart, onCart,
                    if (stats.inCart == 0) stringResource(R.string.settings_cart_empty)
                    else pluralStringResource(R.plurals.settings_cart_items, stats.inCart, stats.inCart),
                )
                SettingRow(
                    R.string.settings_orders, StashistaIcons.CheckCircle, onOrders,
                    if (stats.orders == 0) stringResource(R.string.settings_orders_empty)
                    else pluralStringResource(R.plurals.settings_orders_count, stats.orders, stats.orders),
                )
                SettingRow(R.string.settings_folders, StashistaIcons.Folder, onFolders, stringResource(R.string.settings_folders_hint))
                SettingRow(R.string.settings_personal, StashistaIcons.Person, onPersonal, stringResource(R.string.settings_personal_hint))
                SettingRow(R.string.settings_history, StashistaIcons.History, onHistory, stringResource(R.string.settings_history_hint))
                SettingRow(R.string.settings_browser, StashistaIcons.Browser, onBrowser, stringResource(R.string.settings_browser_hint))
            }

            Section(R.string.settings_appearance) {
                Column(Modifier.selectableGroup()) {
                    ThemeRow(ThemeMode.SYSTEM, R.string.settings_theme_system, state.themeMode, actions)
                    ThemeRow(ThemeMode.LIGHT, R.string.settings_theme_light, state.themeMode, actions)
                    ThemeRow(ThemeMode.DARK, R.string.settings_theme_dark, state.themeMode, actions)
                }
            }

            Section(R.string.settings_ai) {
                SettingRow(
                    R.string.settings_ai_title, StashistaIcons.Tidy, onAi,
                    stringResource(if (state.aiOn) R.string.settings_ai_on else R.string.settings_ai_off),
                )
            }

            Section(R.string.settings_duplicates) {
                Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(stringResource(R.string.settings_duplicates_title), style = MaterialTheme.typography.bodyLarge, color = colors.text)
                    Text(stringResource(R.string.settings_duplicates_body), style = MaterialTheme.typography.bodySmall, color = colors.text2)
                }
            }

            Section(R.string.settings_tools) {
                val refresh = state.refresh
                SettingRow(
                    R.string.settings_tool_prices, StashistaIcons.Refresh, actions::refreshPrices,
                    when {
                        refresh.running && refresh.total > 0 -> stringResource(R.string.settings_tool_prices_progress, refresh.done, refresh.total)
                        refresh.running -> stringResource(R.string.settings_tool_prices_checking)
                        stats.missingPrices == 0 -> stringResource(R.string.settings_tool_prices_none)
                        else -> pluralStringResource(R.plurals.settings_tool_prices_missing, stats.missingPrices, stats.missingPrices)
                    },
                    busy = refresh.running,
                )
                SettingRow(
                    R.string.settings_tool_recheck, StashistaIcons.Tidy, actions::recheck,
                    stringResource(if (state.rechecking) R.string.settings_tool_recheck_running else R.string.settings_tool_recheck_hint),
                    busy = state.rechecking,
                )
                val processing = state.processing
                SettingRow(
                    R.string.settings_tool_pending, StashistaIcons.Sync, actions::processPending,
                    when {
                        processing.running -> stringResource(R.string.settings_tool_pending_running, processing.current, processing.total)
                        stats.pending > 0 -> pluralStringResource(R.plurals.settings_tool_pending_waiting, stats.pending, stats.pending)
                        else -> stringResource(R.string.settings_tool_pending_none)
                    },
                    busy = processing.running,
                )
            }
        }
        SnackbarHost(snackbar)
    }
}

@Composable
private fun Section(title: Int, content: @Composable () -> Unit) {
    val colors = StashistaTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.text2)
        Surface(Modifier.fillMaxWidth(), shape = StashistaTheme.shapes.card, color = colors.surface, contentColor = colors.text) {
            Column { content() }
        }
    }
}

@Composable
private fun StatsCard(stats: LibraryStats) {
    val colors = StashistaTheme.colors
    val cells = listOf(
        R.string.settings_stat_links to stats.links, R.string.settings_stat_products to stats.products,
        R.string.settings_stat_websites to stats.websites, R.string.settings_stat_social to stats.social,
        R.string.settings_stat_pending to stats.pending, R.string.settings_stat_cart to stats.inCart,
        R.string.settings_stat_orders to stats.orders, R.string.settings_stat_folders to stats.folders,
    )
    Section(R.string.settings_stats) {
        Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            cells.chunked(4).forEach { rowCells ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    rowCells.forEach { (label, value) ->
                        val name = stringResource(label)
                        val spoken = stringResource(R.string.settings_stat_spoken, name, value)
                        Column(
                            Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = spoken },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(value.toString(), Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleMedium, color = colors.text, maxLines = 1)
                            Text(name, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelSmall, color = colors.text2, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

/** One tappable row: icon, title, one line of status. At least 48 dp high, so it also works at 200% text. */
@Composable
private fun SettingRow(
    title: Int,
    icon: ImageVector,
    onClick: () -> Unit,
    subtitle: String,
    busy: Boolean = false,
) {
    val colors = StashistaTheme.colors
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.touchTarget)
            .clickable(enabled = !busy, role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.l, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
        Icon(icon, null, tint = colors.text2)
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge, color = colors.text)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.text2)
        }
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun ThemeRow(mode: ThemeMode, label: Int, current: ThemeMode, actions: SettingsActions) {
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.touchTarget)
            .selectable(current == mode, role = Role.RadioButton, onClick = { actions.setThemeMode(mode) })
            .padding(horizontal = Spacing.l),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
        RadioButton(current == mode, onClick = null)
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, color = StashistaTheme.colors.text)
    }
}

internal fun noticeText(r: Resources, notice: SettingsNotice): String = when (notice) {
    SettingsNotice.PricesBusy -> r.getString(R.string.settings_notice_prices_busy)
    is SettingsNotice.PricesStarted ->
        if (notice.missing == 0) r.getString(R.string.settings_notice_prices_none)
        else r.getQuantityString(R.plurals.settings_notice_prices_started, notice.missing, notice.missing)
    SettingsNotice.ProcessingBusy -> r.getString(R.string.settings_notice_processing_busy)
    is SettingsNotice.ProcessingStarted ->
        r.getString(if (notice.pending == 0) R.string.settings_notice_processing_none else R.string.settings_notice_processing_started)
    is SettingsNotice.RecheckDone ->
        if (notice.fixed == 0) r.getString(R.string.settings_notice_recheck_ok)
        else r.getQuantityString(R.plurals.settings_notice_recheck_fixed, notice.fixed, notice.fixed)
    is SettingsNotice.RecheckFailed -> r.getString(R.string.settings_notice_recheck_failed, failureText(notice.reason))
}
