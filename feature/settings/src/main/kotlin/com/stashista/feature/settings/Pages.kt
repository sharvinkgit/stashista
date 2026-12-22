package com.stashista.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppSettings
import com.stashista.core.model.shelf.ShelfSort
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.BoxDivider
import com.stashista.core.ui.shell.BoxRow
import com.stashista.core.ui.shell.RowBox
import com.stashista.core.ui.shell.SectionLabel
import com.stashista.core.ui.shell.SheetChoice
import com.stashista.core.ui.shell.ToastMessage
import com.stashista.core.ui.shell.ToggleRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.stashista.core.ui.R as UiR

@Composable
internal fun TidyPage(state: SettingsState, toast: ToastMessage?, actions: SettingsActions, onBack: () -> Unit) {
    val stats = (state.stats as? com.stashista.core.model.Load.Ready)?.value ?: LibraryStats()
    val refresh = state.refresh
    val processing = state.processing
    SettingsPage(stringResource(R.string.settings_tidy), onBack, toast, actions::noticeShown) {
        RowBox {
            BoxRow(
                stringResource(R.string.settings_tool_prices), icon = StashistaIcons.Refresh,
                onClick = actions::refreshPrices.takeUnless { refresh.running },
                second = when {
                    refresh.running && refresh.total > 0 -> stringResource(R.string.settings_tool_prices_progress, refresh.done, refresh.total)
                    refresh.running -> stringResource(R.string.settings_tool_prices_checking)
                    stats.missingPrices == 0 -> stringResource(R.string.settings_tool_prices_none)
                    else -> pluralStringResource(R.plurals.settings_tool_prices_missing, stats.missingPrices, stats.missingPrices)
                },
            )
            BoxDivider()
            BoxRow(
                stringResource(R.string.settings_tool_recheck), icon = StashistaIcons.Tidy,
                onClick = actions::recheck.takeUnless { state.rechecking },
                second = stringResource(if (state.rechecking) R.string.settings_tool_recheck_running else R.string.settings_tool_recheck_hint),
            )
            BoxDivider()
            BoxRow(
                stringResource(R.string.settings_tool_pending), icon = StashistaIcons.Sync,
                onClick = actions::processPending.takeUnless { processing.running },
                second = when {
                    processing.running -> stringResource(R.string.settings_tool_pending_running, processing.current, processing.total)
                    stats.pending > 0 -> pluralStringResource(R.plurals.settings_tool_pending_waiting, stats.pending, stats.pending)
                    else -> stringResource(R.string.settings_tool_pending_none)
                },
            )
        }
        Answer(stringResource(R.string.settings_duplicates_title), stringResource(R.string.settings_duplicates_body))
    }
}

private val videoSorts = listOf(
    ShelfSort.NEWEST to UiR.string.filter_sort_newest,
    ShelfSort.OLDEST to UiR.string.filter_sort_oldest,
    ShelfSort.LONGEST to UiR.string.filter_sort_longest,
    ShelfSort.SHORTEST to UiR.string.filter_sort_shortest,
    ShelfSort.NAME to UiR.string.filter_sort_name,
)

@Composable
internal fun VideoPage(settings: AppSettings, change: ((AppSettings) -> AppSettings) -> Unit, onBack: () -> Unit) {
    var sorting by rememberSaveable { mutableStateOf(false) }
    SettingsPage(stringResource(R.string.settings_video), onBack) {
        SectionLabel(stringResource(R.string.video_apps))
        Note(stringResource(R.string.video_apps_hint))
        RowBox {
            videoApps.forEachIndexed { index, app ->
                if (index > 0) BoxDivider()
                Row(
                    Modifier.fillMaxWidth().heightIn(min = Sizes.settingsRow)
                        .toggleable(app in settings.videoApps, role = Role.Checkbox) { on ->
                            change { it.copy(videoApps = if (on) it.videoApps + app else it.videoApps - app) }
                        }
                        .padding(horizontal = Spacing.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(app, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = StashistaTheme.colors.text)
                    Checkbox(app in settings.videoApps, null)
                }
            }
        }
        SectionLabel(stringResource(R.string.settings_saving))
        RowBox {
            BoxRow(
                stringResource(R.string.video_sort), onClick = { sorting = true }, icon = StashistaIcons.Sort,
                value = videoSorts.firstOrNull { it.first == settings.videoSort }?.let { stringResource(it.second) },
            )
            BoxDivider()
            ToggleRow(
                stringResource(R.string.video_open), settings.openLinksInApps,
                { on -> change { it.copy(openLinksInApps = on) } },
                icon = StashistaIcons.OpenExternal,
            )
        }
    }
    if (sorting) {
        AppSheet(stringResource(R.string.video_sort), { sorting = false }) {
            videoSorts.forEach { (sort, label) ->
                SheetChoice(
                    stringResource(label), { change { it.copy(videoSort = sort) }; sorting = false },
                    selected = settings.videoSort == sort,
                )
            }
        }
    }
}

@Composable
internal fun HowToSavePage(onBack: () -> Unit) {
    val colors = StashistaTheme.colors
    val app = stringResource(UiR.string.app_name)
    val steps = listOf(
        stringResource(R.string.how_step1_title) to stringResource(R.string.how_step1_body),
        stringResource(R.string.how_step2_title) to stringResource(R.string.how_step2_body),
        stringResource(R.string.how_step3_title, app) to stringResource(R.string.how_step3_body),
    )
    SettingsPage(stringResource(R.string.settings_how), onBack) {
        steps.forEachIndexed { index, (title, body) ->
            RowBox(Modifier.padding(top = Spacing.m)) {
                Row(
                    Modifier.padding(Spacing.m).semantics(mergeDescendants = true) {},
                    horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                ) {
                    Box(Modifier.size(32.dp).background(colors.action, CircleShape), contentAlignment = Alignment.Center) {
                        Text((index + 1).toString(), style = MaterialTheme.typography.labelLarge, color = colors.onAction)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, color = colors.text)
                        Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.text2)
                    }
                }
            }
        }
        Note(stringResource(R.string.how_note), Modifier.padding(top = Spacing.m))
    }
}

@Composable
internal fun HelpPage(onBack: () -> Unit) {
    val app = stringResource(UiR.string.app_name)
    SettingsPage(stringResource(R.string.settings_help), onBack) {
        Answer(stringResource(R.string.help_save_q), stringResource(R.string.help_save_a, app))
        Answer(stringResource(R.string.help_remove_q), stringResource(R.string.help_remove_a))
        Answer(stringResource(R.string.help_find_q), stringResource(R.string.help_find_a))
        Answer(stringResource(R.string.help_small_q), stringResource(R.string.help_small_a))
    }
}

@Composable
internal fun PrivacyPage(onBack: () -> Unit) {
    SettingsPage(stringResource(R.string.settings_privacy), onBack) {
        Answer(stringResource(R.string.privacy_where_q), stringResource(R.string.privacy_where_a))
        Answer(stringResource(R.string.privacy_visit_q), stringResource(R.string.privacy_visit_a))
        Answer(stringResource(R.string.privacy_ai_q), stringResource(R.string.privacy_ai_a))
        Answer(stringResource(R.string.privacy_secret_q), stringResource(R.string.privacy_secret_a))
        Answer(stringResource(R.string.privacy_copy_q), stringResource(R.string.privacy_copy_a))
        Answer(stringResource(R.string.privacy_delete_q), stringResource(R.string.privacy_delete_a))
    }
}

/** Seven quick taps on the version open the key page; TalkBack has an action on the same row instead. */
@Composable
internal fun AboutPage(
    onBack: () -> Unit,
    onKeys: () -> Unit,
    onLicences: () -> Unit,
    onNew: () -> Unit = {},
    clock: () -> Long = android.os.SystemClock::elapsedRealtime,
) {
    val context = LocalContext.current
    val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    val counter = remember { TapCounter() }
    var toast by remember { mutableStateOf<ToastMessage?>(null) }
    val resources = context.resources
    val openKeys = stringResource(R.string.about_open_keys)
    SettingsPage(stringResource(R.string.settings_about), onBack, toast, { toast = null }) {
        RowBox {
            BoxRow(
                stringResource(R.string.about_version, version),
                Modifier.semantics { customActions = listOf(CustomAccessibilityAction(openKeys) { onKeys(); true }) },
                icon = StashistaIcons.Info,
                onClick = {
                    val left = counter.tap(clock())
                    if (left == 0) onKeys()
                    toast = if (left in 1..3) ToastMessage(resources.getQuantityString(R.plurals.about_taps_left, left, left)) else null
                },
            )
            BoxDivider()
            BoxRow(stringResource(R.string.about_new), onClick = onNew, icon = StashistaIcons.Spark)
            BoxDivider()
            BoxRow(stringResource(R.string.about_licences), onClick = onLicences, icon = StashistaIcons.File)
        }
        Note(stringResource(R.string.about_made_by), Modifier.padding(top = Spacing.m))
    }
}

/** Three short lines about this version; rewritten with each release (PARITY L13). */
@Composable
internal fun WhatsNewPage(onBack: () -> Unit) {
    SettingsPage(stringResource(R.string.about_new), onBack) {
        RowBox { Note(stringResource(R.string.about_new_points)) }
    }
}

/** The licence texts shipped in the app's assets. */
@Composable
internal fun LicencesPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val texts by produceState(emptyList<String>(), context) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.list("licences").orEmpty().map { name ->
                    context.assets.open("licences/$name").use { it.reader().readText() }
                }
            }.getOrDefault(emptyList())
        }
    }
    SettingsPage(stringResource(R.string.about_licences), onBack) {
        texts.forEach { text -> RowBox(Modifier.padding(top = Spacing.m)) { Note(text) } }
    }
}
