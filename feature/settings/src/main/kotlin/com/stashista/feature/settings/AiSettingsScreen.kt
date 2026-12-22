package com.stashista.feature.settings

import android.content.res.Resources
import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.model.AiKeyChoice
import com.stashista.core.model.AiKeyInfo
import com.stashista.core.model.AppSettings
import com.stashista.core.model.mayUseAi
import com.stashista.core.ui.consentNoteRes
import com.stashista.core.ui.failureRes
import com.stashista.core.ui.shell.BoxDivider
import com.stashista.core.ui.shell.RowBox
import com.stashista.core.ui.shell.SectionLabel
import com.stashista.core.ui.shell.ToastMessage
import com.stashista.core.ui.shell.ToggleRow
import java.text.DateFormat
import java.util.Date

/** "Now", kept current so that a rest which ends while the page is open disappears. */
@Composable
internal fun rememberNow(keys: List<AiKeyInfo>, clock: () -> Long): Long {
    var now by remember { mutableLongStateOf(clock()) }
    val nextEnd = nextRestEnd(keys, now)
    LaunchedEffect(nextEnd) {
        if (nextEnd != null) {
            kotlinx.coroutines.delay((nextEnd - clock()).coerceAtLeast(0L) + 50L)
            now = clock()
        }
    }
    return now
}

/** A key counts only when its company may be given links. A company the app does not know does not. */
internal fun AiSettingsUi.allows(key: AiKeyInfo, settings: AppSettings = state.settings): Boolean =
    choices.firstOrNull { it.id == key.provider }?.let { settings.mayUseAi(it.companies) } ?: (key.provider == "groq")

@Composable
internal fun AiSettingsPage(
    ui: AiSettingsUi,
    notice: AiNotice?,
    actions: AiSettingsActions,
    onBack: () -> Unit,
    clock: () -> Long = System::currentTimeMillis,
) {
    AiSettingsContent(ui, rememberNow(ui.state.keys, clock), notice, actions, onBack)
}

/** The switches, what is sent and to whom, and today's use. Keys have their own, hidden page. */
@Composable
internal fun AiSettingsContent(ui: AiSettingsUi, now: Long, notice: AiNotice?, actions: AiSettingsActions, onBack: () -> Unit) {
    val resources = LocalContext.current.resources
    val state = ui.state
    val settings = state.settings
    val names = ListFormatter.getInstance()
    val others = ui.reach.companies.filterNot { it == "Groq" }
    val pending = others.filterNot { settings.mayUseAi(listOf(it)) }
    var answered by rememberSaveable { mutableStateOf(false) } // asked once per visit, unless the person taps again
    var askNow by rememberSaveable { mutableStateOf<String?>(null) } // the one company a switch was tapped for
    // One switch for each company (or companies that only work together), so a new one is asked about by itself.
    val groups = (ui.choices.map { choice -> choice.companies.filter { it in others } } + others.map(::listOf))
        .filter { it.isNotEmpty() }
        .fold(emptyList<List<String>>()) { kept, group -> if (group.any { name -> kept.any { name in it } }) kept else kept + listOf(group) }
    val usable = ui.reach.builtInLinksADay != null ||
        state.keys.any { keyStatus(it, now) is KeyStatus.Working && ui.allows(it) }
    val toast = remember(notice) { notice?.let { ToastMessage(aiNoticeText(resources, it)) } }

    SettingsPage(stringResource(R.string.ai_title), onBack, toast, actions::noticeShown) {
        SectionLabel(stringResource(R.string.ai_title))
        RowBox {
            ToggleRow(
                stringResource(R.string.ai_on), settings.aiOn,
                { on -> answered = false; actions.setAiOn(on) },
                icon = StashistaIcons.Spark, second = stringResource(R.string.ai_on_hint),
            )
            groups.forEach { group ->
                BoxDivider()
                ToggleRow(
                    stringResource(R.string.ai_also, names.format(group)), settings.mayUseAi(group),
                    { on ->
                        if (on) {
                            askNow = group.first()
                        } else {
                            answered = true
                            actions.allowCompanies(group, false)
                        }
                    },
                )
            }
            if (settings.aiOn) {
                BoxDivider()
                ToggleRow(
                    stringResource(R.string.ai_auto_sort), settings.aiAutoSort, actions::setAutoSort,
                    second = stringResource(R.string.ai_auto_sort_hint),
                )
                BoxDivider()
                ToggleRow(
                    stringResource(R.string.ai_reels), settings.aiSortReels, actions::setSortReels,
                    second = stringResource(R.string.ai_reels_hint),
                )
            }
        }
        Note(
            when {
                !settings.aiOn -> stringResource(R.string.ai_status_off)
                !usable -> stringResource(R.string.ai_status_resting_all)
                else -> stringResource(R.string.ai_status_ready, state.usedToday, settings.aiDailyLimit)
            },
            Modifier.fillMaxWidth().padding(top = Spacing.s),
        )
        Note(stringResource(R.string.ai_disclosure, names.format(ui.reach.companies.filter { settings.mayUseAi(listOf(it)) })))
        Note(stringResource(com.stashista.core.ui.R.string.ai_can_be_wrong))
        ui.reach.builtInLinksADay?.let { Note(stringResource(R.string.ai_built_in, it)) }
    }

    val tapped = groups.firstOrNull { askNow in it }
    val asked = tapped?.filterNot { settings.mayUseAi(listOf(it)) }.orEmpty()
        .ifEmpty { if (settings.aiOn && !answered) pending else emptyList() }
    if (asked.isNotEmpty()) {
        ConfirmDialog(
            title = stringResource(R.string.ai_consent_title),
            body = consentText(stringResource(R.string.ai_consent_body, names.format(asked)), asked, ui.choices, LocalContext.current.resources),
            yes = stringResource(R.string.ai_consent_yes),
            no = stringResource(R.string.ai_consent_no),
            onYes = { askNow = null; answered = true; actions.allowCompanies(asked, true) },
            onNo = { askNow = null; answered = true },
        )
    }
}

/** [body], then the extra line of each asked company that has one. */
internal fun consentText(body: String, asked: List<String>, choices: List<AiKeyChoice>, resources: Resources): String =
    (listOf(body) + choices.filter { choice -> choice.companies.any { it in asked } }
        .mapNotNull { choice -> consentNoteRes(choice)?.let(resources::getString) ?: choice.consentNote }).joinToString("\n\n")

/** Short date and time in the phone's zone. Tests and screenshots pin the zone to UTC. */
internal fun formatTime(millis: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(millis))

internal fun keyStatusText(r: Resources, status: KeyStatus): String = when (status) {
    KeyStatus.Working -> r.getString(R.string.ai_status_working)
    KeyStatus.NotWorking -> r.getString(R.string.ai_status_not_working)
    KeyStatus.Unreadable -> r.getString(R.string.ai_status_unreadable)
    KeyStatus.Off -> r.getString(R.string.ai_status_key_off)
    is KeyStatus.Resting -> r.getString(R.string.ai_status_resting, formatTime(status.until))
}

internal fun aiNoticeText(r: Resources, notice: AiNotice): String = when (notice) {
    AiNotice.KeySaved -> r.getString(R.string.ai_notice_saved)
    AiNotice.KeyRemoved -> r.getString(R.string.ai_notice_removed)
    is AiNotice.KeyProblemFound -> r.getString(keyProblemText(notice.problem))
    is AiNotice.Problem -> r.getString(failureRes(notice.reason))
    is AiNotice.ModelsRefreshed -> r.getQuantityString(R.plurals.ai_notice_models, notice.count, notice.count)
    is AiNotice.ModelsFailed -> r.getString(R.string.ai_notice_models_failed, r.getString(failureRes(notice.reason)))
}

internal fun keyProblemText(problem: KeyProblem): Int = when (problem) {
    KeyProblem.EMPTY -> R.string.ai_problem_empty
    KeyProblem.HAS_SPACES -> R.string.ai_problem_spaces
    KeyProblem.TOO_SHORT -> R.string.ai_problem_short
}
