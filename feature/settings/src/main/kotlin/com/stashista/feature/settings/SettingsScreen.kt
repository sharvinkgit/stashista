// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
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
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.stashista.core.model.PlainImport
import com.stashista.core.model.ThemeMode
import com.stashista.core.ui.AppLanguage
import com.stashista.core.ui.ErrorState
import com.stashista.core.ui.failureRes
import com.stashista.core.ui.rememberPhoneCheck
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.BoxDivider
import com.stashista.core.ui.shell.BoxRow
import com.stashista.core.ui.shell.IconTouch
import com.stashista.core.ui.shell.SearchField
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.RowBox
import com.stashista.core.ui.shell.SectionLabel
import com.stashista.core.ui.shell.SheetChoice
import com.stashista.core.ui.shell.ToastMessage
import com.stashista.core.ui.shell.ToggleRow
import com.stashista.core.ui.R as UiR

/** The pages under Settings. Only which one is open is kept across a restart, never a draft or a key. */
internal enum class Page { MAIN, AI, KEYS, DETAILS, TIDY, VIDEO, HOW, HELP, PRIVACY, ABOUT, LICENCES, NEW, BACKUP, RESTORE, LINKS, DELETE_ALL, DELETE }

/** Where Back goes from a page. */
internal fun parentOf(page: Page): Page = if (page == Page.KEYS || page == Page.LICENCES || page == Page.NEW) Page.ABOUT else Page.MAIN

@Composable
fun SettingsScreen(
    services: AppServices,
    nav: AppNavigator,
    startOnPersonal: Boolean = false,
    startOnHowTo: Boolean = false,
    startOnBackup: Boolean = false,
    appLockReady: Boolean = false,
) {
    val vm: SettingsViewModel = viewModel(factory = viewModelFactory { initializer { SettingsViewModel(services) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    var page by rememberSaveable {
        mutableStateOf(
            when {
                startOnPersonal -> Page.DETAILS
                startOnHowTo -> Page.HOW
                startOnBackup -> Page.BACKUP
                else -> Page.MAIN
            },
        )
    }
    val back = { page = parentOf(page) }
    if (page != Page.MAIN) BackHandler(onBack = back)
    val resources = LocalContext.current.resources
    val toast = remember(notice) { notice?.let { ToastMessage(noticeText(resources, it)) } } // a new object restarts its timer
    val plain = services.plainLinks.state.collectAsStateWithLifecycle().value

    // Both ways need the phone's own check. A phone without a screen lock cannot switch it on, and may always switch it off.
    val locks = state.settings.appLock
    val switchLock = { vm.change { it.copy(appLock = !it.appLock) } }
    val check = rememberPhoneCheck(stringResource(if (locks) R.string.settings_applock_off else R.string.settings_applock_on), switchLock)
    val onAppLock = {
        if (!check()) {
            if (locks) switchLock() else vm.notice.value = SettingsNotice.NoScreenLock
        }
    }

    when (page) {
        Page.MAIN -> SettingsContent(
            state, toast, vm,
            onBack = nav::back,
            onPage = { page = it },
            onRemoved = nav::openRemoved,
            onProfile = nav::openProfilePage,
            onAppLock = if (appLockReady) onAppLock else null,
            adding = plain as? PlainImport.Adding,
        )
        Page.LINKS -> LinksPage(services.plainLinks, back)
        Page.BACKUP, Page.RESTORE -> {
            val backupVm: BackupViewModel = viewModel(factory = viewModelFactory { initializer { BackupViewModel(services) } })
            if (page == Page.BACKUP) BackupPage(backupVm, state.settings.lastBackupAt, back) else RestorePage(backupVm, back)
        }
        Page.DELETE_ALL, Page.DELETE -> {
            val shredVm: ShredViewModel = viewModel(factory = viewModelFactory { initializer { ShredViewModel(services) } })
            // Keyed: the two pages keep their own ticks.
            key(page) { ShredPage(shredVm, page == Page.DELETE_ALL, back, onKeepCopy = { page = Page.BACKUP }) }
        }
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
        Page.ABOUT -> AboutPage(back, onKeys = { page = Page.KEYS }, onLicences = { page = Page.LICENCES }, onNew = { page = Page.NEW })
        Page.NEW -> WhatsNewPage(back)
        Page.LICENCES -> LicencesPage(back)
    }
}

private enum class Sheet { LANGUAGE, TEXT_SIZE, PER_ROW, START, NUMBERS }

/** One row of the main list; [title] and [words] are what the search looks in. */
private class Entry(val title: String, val words: String = "", val row: @Composable () -> Unit)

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
    /** Null = the two rows are not shown. */
    onAppLock: (() -> Unit)? = null,
    adding: PlainImport.Adding? = null,
) {
    var query by rememberSaveable { mutableStateOf<String?>(null) } // null = the search is closed
    val closeSearch = { query = null }
    if (query != null) BackHandler(onBack = closeSearch)
    val settings = state.settings
    val stats = (state.stats as? Load.Ready)?.value
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val appName = stringResource(UiR.string.app_name)
    val context = LocalContext.current
    val language = AppLanguage.chosen(context)

    val start = stringResource(R.string.settings_start, appName)
    val sections = listOf(
        R.string.settings_see to listOf(
            link(
                R.string.settings_language, StashistaIcons.Websites, second = stringResource(languageName(language)),
                words = R.string.settings_words_language,
            ) { sheet = Sheet.LANGUAGE },
            link(R.string.settings_text_size, StashistaIcons.TextSize, value = stringResource(textSizeName(textSizeOf(settings.textScale)))) {
                sheet = Sheet.TEXT_SIZE
            },
            link(R.string.settings_per_row, StashistaIcons.Columns, value = settings.itemsPerRow.toString()) { sheet = Sheet.PER_ROW },
            switch(R.string.settings_theme_phone, StashistaIcons.Device, settings.themeMode == ThemeMode.SYSTEM) { same ->
                val mode = if (same) ThemeMode.SYSTEM else if (dark) ThemeMode.DARK else ThemeMode.LIGHT
                actions.change { it.copy(themeMode = mode) }
            },
            switch(R.string.settings_dark, StashistaIcons.Moon, dark) { on ->
                actions.change { it.copy(themeMode = if (on) ThemeMode.DARK else ThemeMode.LIGHT) }
            },
            switch(R.string.settings_motion, StashistaIcons.PlayCircle, settings.reduceMotion) { on ->
                actions.change { it.copy(reduceMotion = on) }
            },
        ),
        R.string.settings_saving to listOf(
            link(R.string.settings_how, StashistaIcons.Share) { onPage(Page.HOW) },
            Entry(start) {
                BoxRow(start, onClick = { sheet = Sheet.START }, icon = StashistaIcons.Home, value = stringResource(startName(settings.startTab)))
            },
            link(R.string.settings_video, StashistaIcons.Tune, second = stringResource(R.string.settings_video_hint)) { onPage(Page.VIDEO) },
            link(
                R.string.settings_ai_title, StashistaIcons.Spark,
                second = stringResource(if (settings.aiOn) R.string.settings_ai_on else R.string.settings_ai_off),
            ) { onPage(Page.AI) },
            link(R.string.settings_details, StashistaIcons.Notes, second = stringResource(R.string.settings_details_hint)) {
                onPage(Page.DETAILS)
            },
            link(R.string.settings_tidy, StashistaIcons.Tidy, second = stringResource(R.string.settings_tidy_hint)) { onPage(Page.TIDY) },
        ),
        R.string.settings_safe to listOfNotNull(
            link(
                R.string.backup_title, StashistaIcons.Cloud, second = stringResource(R.string.backup_last, lastCopyText(settings.lastBackupAt)),
                words = R.string.settings_words_copy,
            ) { onPage(Page.BACKUP) },
            link(R.string.restore_title, StashistaIcons.Bring, words = R.string.settings_words_restore) { onPage(Page.RESTORE) },
            link(
                R.string.links_title, StashistaIcons.Download, words = R.string.links_words,
                second = adding?.let { stringResource(R.string.links_adding, it.done, it.total) },
            ) { onPage(Page.LINKS) },
            switch(R.string.settings_ask, StashistaIcons.Warning, settings.askBeforeRemoving) { on ->
                actions.change { it.copy(askBeforeRemoving = on) }
            },
            link(R.string.settings_removed, StashistaIcons.Undo, onClick = onRemoved),
            if (onAppLock == null) null else switch(
                R.string.settings_applock, StashistaIcons.Lock, settings.appLock, stringResource(R.string.settings_applock_hint),
            ) { onAppLock() },
            if (onAppLock == null) null else switch(
                R.string.settings_hide_recents, StashistaIcons.Shield, settings.hideInRecents,
                stringResource(R.string.settings_hide_recents_hint),
            ) { on -> actions.change { it.copy(hideInRecents = on) } },
        ),
        R.string.settings_help_privacy to listOf(
            link(R.string.settings_help, StashistaIcons.Help) { onPage(Page.HELP) },
            link(R.string.settings_privacy, StashistaIcons.Shield) { onPage(Page.PRIVACY) },
            link(R.string.settings_about, StashistaIcons.Info, words = R.string.settings_words_about) { onPage(Page.ABOUT) },
        ),
        R.string.settings_you to listOf(link(R.string.settings_profile, StashistaIcons.Person, onClick = onProfile)),
        R.string.settings_delete to listOf(
            link(R.string.shred_all_title, StashistaIcons.Delete, words = R.string.settings_words_delete) { onPage(Page.DELETE_ALL) },
            link(R.string.shred_choose_title, StashistaIcons.Delete, words = R.string.settings_words_delete) { onPage(Page.DELETE) },
        ),
    )
    val wanted = query?.trim().orEmpty()
    val searchLabel = stringResource(R.string.settings_search)

    SettingsPage(
        stringResource(R.string.settings_title), onBack, toast, actions::noticeShown,
        actions = { IconTouch(StashistaIcons.Search, searchLabel, { query = if (query == null) "" else null }) },
        top = { query?.let { SearchField(it, { typed -> query = typed }, stringResource(R.string.settings_search_hint)) } },
    ) {
        if (wanted.isNotEmpty()) {
            val found = sections.flatMap { it.second }
                .filter { it.title.contains(wanted, ignoreCase = true) || it.words.contains(wanted, ignoreCase = true) }
            if (found.isEmpty()) Note(stringResource(R.string.settings_search_none)) else Rows(found, Modifier.padding(top = Spacing.m))
        } else {
            val failed = state.stats as? Load.Failed
            if (failed != null) {
                ErrorState(stringResource(R.string.settings_error), failed.reason, actions::retry, Modifier.fillMaxWidth())
            } else {
                Treasure(stats) { sheet = Sheet.NUMBERS }
            }
            sections.forEach { (title, entries) ->
                SectionLabel(stringResource(title))
                Rows(entries)
            }
        }
    }

    val close = { sheet = null }
    when (sheet) {
        Sheet.LANGUAGE -> AppSheet(stringResource(R.string.settings_language), close) {
            (listOf<String?>(null) + AppLanguage.TAGS).forEach { tag ->
                SheetChoice(
                    stringResource(languageName(tag)),
                    {
                        close()
                        actions.change { it.copy(language = tag) }
                        AppLanguage.set(context, tag)
                    },
                    selected = language == tag,
                )
            }
        }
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

@Composable
private fun Rows(entries: List<Entry>, modifier: Modifier = Modifier) {
    RowBox(modifier) {
        entries.forEachIndexed { index, entry ->
            if (index > 0) BoxDivider()
            entry.row()
        }
    }
}

@Composable
private fun link(title: Int, icon: ImageVector, second: String? = null, value: String? = null, words: Int? = null, onClick: () -> Unit): Entry {
    val name = stringResource(title)
    return Entry(name, listOfNotNull(second, words?.let { stringResource(it) }).joinToString(" ")) {
        BoxRow(name, onClick = onClick, icon = icon, second = second, value = value)
    }
}

@Composable
private fun switch(title: Int, icon: ImageVector, checked: Boolean, second: String? = null, onChange: (Boolean) -> Unit): Entry {
    val name = stringResource(title)
    return Entry(name, second.orEmpty()) { ToggleRow(name, checked, onChange, icon = icon, second = second) }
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

private fun languageName(tag: String?) = when (tag) {
    "en" -> R.string.settings_language_en
    "hi" -> R.string.settings_language_hi
    "mr" -> R.string.settings_language_mr
    else -> R.string.settings_language_phone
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
    is SettingsNotice.RecheckFailed -> r.getString(R.string.settings_notice_recheck_failed, r.getString(failureRes(notice.reason)))
    SettingsNotice.SaveFailed -> r.getString(failureRes(com.stashista.core.model.Failure.STORAGE))
    SettingsNotice.NoScreenLock -> r.getString(R.string.settings_applock_none)
}
