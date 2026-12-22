package com.stashista.feature.settings

import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaLogo
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.Load
import com.stashista.core.model.MainTab
import com.stashista.core.model.ThemeMode
import com.stashista.core.ui.ErrorState
import com.stashista.core.ui.failureText
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.BoxDivider
import com.stashista.core.ui.shell.BoxRow
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.RowBox
import com.stashista.core.ui.shell.SectionLabel
import com.stashista.core.ui.shell.SheetChoice
import com.stashista.core.ui.shell.ToastMessage
import com.stashista.core.ui.shell.ToggleRow
import com.stashista.core.ui.R as UiR

/** The pages under Settings. Only which one is open is kept across a restart, never a draft or a key. */
internal enum class Page { MAIN, AI, KEYS, DETAILS, TIDY, VIDEO, HOW, HELP, PRIVACY, ABOUT, LICENCES }

/** Where Back goes from a page. */
internal fun parentOf(page: Page): Page = if (page == Page.KEYS || page == Page.LICENCES) Page.ABOUT else Page.MAIN

@Composable
fun SettingsScreen(services: AppServices, nav: AppNavigator, startOnPersonal: Boolean = false, startOnHowTo: Boolean = false) {
    val vm: SettingsViewModel = viewModel(factory = viewModelFactory { initializer { SettingsViewModel(services) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    var page by rememberSaveable {
        mutableStateOf(if (startOnPersonal) Page.DETAILS else if (startOnHowTo) Page.HOW else Page.MAIN)
    }
    val back = { page = parentOf(page) }
    if (page != Page.MAIN) BackHandler(onBack = back)
    val resources = LocalContext.current.resources
    val toast = remember(notice) { notice?.let { ToastMessage(noticeText(resources, it)) } } // a new object restarts its timer

    when (page) {
        Page.MAIN -> SettingsContent(
            state, toast, vm,
            onBack = nav::back,
            onPage = { page = it },
            onRemoved = nav::openRemoved,
            onProfile = nav::openProfilePage,
        )
        Page.AI, Page.KEYS -> {
            val aiVm: AiSettingsViewModel =
                viewModel(factory = viewModelFactory { initializer { AiSettingsViewModel(services, createSavedStateHandle()) } })
            val ui by aiVm.ui.collectAsStateWithLifecycle()
            val aiNotice by aiVm.notice.collectAsStateWithLifecycle()
            if (page == Page.AI) AiSettingsPage(ui, aiNotice, aiVm, back) else KeysPage(ui, aiNotice, aiVm, back)
        }
        Page.DETAILS -> {
            val personalVm: PersonalDetailsViewModel =
                viewModel(factory = viewModelFactory { initializer { PersonalDetailsViewModel(services) } })
            val details by personalVm.details.collectAsStateWithLifecycle()
            val problem by personalVm.problem.collectAsStateWithLifecycle()
            PersonalDetailsPage(details, problem, personalVm, back)
        }
        Page.TIDY -> TidyPage(state, toast, vm, back)
        Page.VIDEO -> VideoPage(state.settings, vm::change, back)
        Page.HOW -> HowToSavePage(back)
        Page.HELP -> HelpPage(back)
        Page.PRIVACY -> PrivacyPage(back)
        Page.ABOUT -> AboutPage(back, onKeys = { page = Page.KEYS }, onLicences = { page = Page.LICENCES })
        Page.LICENCES -> LicencesPage(back)
    }
}

private enum class Sheet { TEXT_SIZE, PER_ROW, START, NUMBERS }

/** The screen without its services, so tests and screenshots can feed it any state. */
@Composable
internal fun SettingsContent(
    state: SettingsState,
    toast: ToastMessage?,
    actions: SettingsActions,
    onBack: () -> Unit,
    onPage: (Page) -> Unit,
    onRemoved: () -> Unit,
    onProfile: () -> Unit,
) {
    val settings = state.settings
    val stats = (state.stats as? Load.Ready)?.value
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val appName = stringResource(UiR.string.app_name)

    SettingsPage(stringResource(R.string.settings_title), onBack, toast, actions::noticeShown) {
        val failed = state.stats as? Load.Failed
        if (failed != null) {
            ErrorState(stringResource(R.string.settings_error), failed.reason, actions::retry, Modifier.fillMaxWidth())
        } else {
            Treasure(stats) { sheet = Sheet.NUMBERS }
        }

        SectionLabel(stringResource(R.string.settings_see))
        RowBox {
            BoxRow(
                stringResource(R.string.settings_text_size), onClick = { sheet = Sheet.TEXT_SIZE }, icon = StashistaIcons.TextSize,
                value = stringResource(textSizeName(textSizeOf(settings.textScale))),
            )
            BoxDivider()
            BoxRow(
                stringResource(R.string.settings_per_row), onClick = { sheet = Sheet.PER_ROW }, icon = StashistaIcons.Columns,
                value = settings.itemsPerRow.toString(),
            )
            BoxDivider()
            ToggleRow(
                stringResource(R.string.settings_theme_phone), settings.themeMode == ThemeMode.SYSTEM,
                { same ->
                    val mode = if (same) ThemeMode.SYSTEM else if (dark) ThemeMode.DARK else ThemeMode.LIGHT
                    actions.change { it.copy(themeMode = mode) }
                },
                icon = StashistaIcons.Device,
            )
            BoxDivider()
            ToggleRow(
                stringResource(R.string.settings_dark), dark,
                { on -> actions.change { it.copy(themeMode = if (on) ThemeMode.DARK else ThemeMode.LIGHT) } },
                icon = StashistaIcons.Moon,
            )
            BoxDivider()
            ToggleRow(
                stringResource(R.string.settings_motion), settings.reduceMotion,
                { on -> actions.change { it.copy(reduceMotion = on) } },
                icon = StashistaIcons.PlayCircle,
            )
        }

        SectionLabel(stringResource(R.string.settings_saving))
        RowBox {
            BoxRow(stringResource(R.string.settings_how), onClick = { onPage(Page.HOW) }, icon = StashistaIcons.Share)
            BoxDivider()
            BoxRow(
                stringResource(R.string.settings_start, appName), onClick = { sheet = Sheet.START }, icon = StashistaIcons.Home,
                value = stringResource(startName(settings.startTab)),
            )
            BoxDivider()
            BoxRow(
                stringResource(R.string.settings_video), onClick = { onPage(Page.VIDEO) }, icon = StashistaIcons.Tune,
                second = stringResource(R.string.settings_video_hint),
            )
            BoxDivider()
            BoxRow(
                stringResource(R.string.settings_ai_title), onClick = { onPage(Page.AI) }, icon = StashistaIcons.Spark,
                second = stringResource(if (settings.aiOn) R.string.settings_ai_on else R.string.settings_ai_off),
            )
            BoxDivider()
            BoxRow(
                stringResource(R.string.settings_details), onClick = { onPage(Page.DETAILS) }, icon = StashistaIcons.Notes,
                second = stringResource(R.string.settings_details_hint),
            )
            BoxDivider()
            BoxRow(
                stringResource(R.string.settings_tidy), onClick = { onPage(Page.TIDY) }, icon = StashistaIcons.Tidy,
                second = stringResource(R.string.settings_tidy_hint),
            )
        }

        SectionLabel(stringResource(R.string.settings_safe))
        RowBox {
            ToggleRow(
                stringResource(R.string.settings_ask), settings.askBeforeRemoving,
                { on -> actions.change { it.copy(askBeforeRemoving = on) } },
                icon = StashistaIcons.Warning,
            )
            BoxDivider()
            BoxRow(stringResource(R.string.settings_removed), onClick = onRemoved, icon = StashistaIcons.Undo)
        }

        SectionLabel(stringResource(R.string.settings_help_privacy))
        RowBox {
            BoxRow(stringResource(R.string.settings_help), onClick = { onPage(Page.HELP) }, icon = StashistaIcons.Help)
            BoxDivider()
            BoxRow(stringResource(R.string.settings_privacy), onClick = { onPage(Page.PRIVACY) }, icon = StashistaIcons.Shield)
            BoxDivider()
            BoxRow(stringResource(R.string.settings_about), onClick = { onPage(Page.ABOUT) }, icon = StashistaIcons.Info)
        }

        SectionLabel(stringResource(R.string.settings_you))
        RowBox { BoxRow(stringResource(R.string.settings_profile), onClick = onProfile, icon = StashistaIcons.Person) }
    }

    val close = { sheet = null }
    when (sheet) {
        Sheet.TEXT_SIZE -> AppSheet(stringResource(R.string.settings_text_size), close) {
            RowBox(Modifier.padding(bottom = Spacing.s)) {
                Column(Modifier.padding(Spacing.m)) {
                    Text(stringResource(R.string.settings_text_sample), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.settings_text_sample_note),
                        style = MaterialTheme.typography.bodySmall, color = StashistaTheme.colors.text2,
                    )
                }
            }
            textScales.forEach { scale ->
                SheetChoice(
                    stringResource(textSizeName(scale)), { actions.change { it.copy(textScale = scale) } },
                    selected = textSizeOf(settings.textScale) == scale,
                )
            }
            PrimaryButton(stringResource(R.string.settings_done), close, Modifier.fillMaxWidth().padding(top = Spacing.s))
        }
        Sheet.PER_ROW -> AppSheet(stringResource(R.string.settings_per_row), close) {
            listOf(3 to "3", 2 to stringResource(R.string.settings_per_row_two)).forEach { (count, label) ->
                SheetChoice(label, { actions.change { it.copy(itemsPerRow = count) }; close() }, selected = settings.itemsPerRow == count)
            }
        }
        Sheet.START -> AppSheet(stringResource(R.string.settings_start, appName), close) {
            listOf(MainTab.HOME, MainTab.VIDEOS, MainTab.SHOPPING, MainTab.OTHERS).forEach { tab ->
                SheetChoice(
                    stringResource(startName(tab)), { actions.change { it.copy(startTab = tab) }; close() },
                    selected = settings.startTab == tab,
                )
            }
        }
        Sheet.NUMBERS -> AppSheet(stringResource(R.string.settings_treasure), close) { Numbers(stats ?: LibraryStats()) }
        null -> Unit
    }
}

/** The yellow card on top: what is saved, by kind. Tapping it shows every number. */
@Composable
private fun Treasure(stats: LibraryStats?, onClick: () -> Unit) {
    val colors = StashistaTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(StashistaTheme.shapes.box).background(colors.container)
            .clickable(enabled = stats != null, role = Role.Button, onClick = onClick).padding(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        StashistaLogo(Modifier.size(44.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_treasure), style = MaterialTheme.typography.titleMedium, color = colors.onContainer)
            Text(
                if (stats == null) {
                    stringResource(R.string.settings_treasure_counting)
                } else {
                    stringResource(
                        R.string.settings_treasure_counts,
                        pluralStringResource(R.plurals.settings_videos, stats.videos, stats.videos),
                        pluralStringResource(R.plurals.settings_products, stats.shopping, stats.shopping),
                        pluralStringResource(R.plurals.settings_others, stats.others, stats.others),
                    )
                },
                style = MaterialTheme.typography.bodySmall, color = colors.onContainer,
            )
        }
    }
}

@Composable
private fun Numbers(stats: LibraryStats) {
    listOf(
        R.string.settings_stat_links to stats.links, R.string.settings_stat_videos to stats.videos,
        R.string.settings_stat_products to stats.shopping, R.string.settings_stat_others to stats.others,
        R.string.settings_stat_folders to stats.folders, R.string.settings_stat_pending to stats.pending,
        R.string.settings_stat_cart to stats.inCart, R.string.settings_stat_orders to stats.orders,
    ).forEach { (label, value) ->
        val name = stringResource(label)
        val spoken = stringResource(R.string.settings_stat_spoken, name, value)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.m, vertical = Spacing.s)
                .semantics(mergeDescendants = true) { contentDescription = spoken },
        ) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(value.toString(), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun textSizeName(scale: Float) = when (scale) {
    1f -> R.string.settings_text_normal
    textScales[1] -> R.string.settings_text_big
    else -> R.string.settings_text_biggest
}

private fun startName(tab: MainTab) = when (tab) {
    MainTab.VIDEOS -> R.string.settings_start_videos
    MainTab.SHOPPING, MainTab.PRODUCTS -> R.string.settings_start_shopping
    MainTab.OTHERS, MainTab.WEBSITES -> R.string.settings_start_others
    else -> R.string.settings_start_home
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
    SettingsNotice.SaveFailed -> failureText(com.stashista.core.model.Failure.STORAGE)
}
