package com.stashista.feature.settings

import android.icu.text.ListFormatter
import android.content.res.Resources
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiKeyInfo
import com.stashista.core.model.KeyTest
import com.stashista.core.ui.SecureWindow
import com.stashista.core.ui.failureText
import java.text.DateFormat
import java.util.Date

/** Keeps "now" current, so a rest that ends while the page is open disappears (compared with the clock at drawing time). */
@Composable
internal fun AiSettingsPage(
    ui: AiSettingsUi,
    notice: AiNotice?,
    actions: AiSettingsActions,
    onBack: () -> Unit,
    clock: () -> Long = System::currentTimeMillis,
) {
    var now by remember { mutableLongStateOf(clock()) }
    val nextEnd = nextRestEnd(ui.state.keys, now)
    LaunchedEffect(nextEnd) {
        if (nextEnd != null) {
            kotlinx.coroutines.delay((nextEnd - clock()).coerceAtLeast(0L) + 50L)
            now = clock()
        }
    }
    AiSettingsContent(ui, now, notice, actions, onBack)
}

/** The page without its services, so tests and screenshots can feed it any state. */
@Composable
internal fun AiSettingsContent(ui: AiSettingsUi, now: Long, notice: AiNotice?, actions: AiSettingsActions, onBack: () -> Unit) {
    val colors = StashistaTheme.colors
    val resources = LocalContext.current.resources
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbar.showSnackbar(aiNoticeText(resources, notice))
            actions.noticeShown()
        }
    }
    SecureWindow() // the key field: no screenshots (SECURITY_PLAN 6)
    BackHandler(onBack = onBack)
    val state = ui.state
    val settings = state.settings
    var typed by remember { mutableStateOf("") } // the key being entered: in memory only, never saved state
    val usable = ui.reach.builtInLinksADay != null || state.keys.any { keyStatus(it, now) is KeyStatus.Working }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(Modifier.fillMaxWidth().padding(start = Spacing.xs, end = Spacing.screenEdge), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.defaultMinSize(Spacing.touchTarget, Spacing.touchTarget)) {
                Icon(StashistaIcons.Back, stringResource(R.string.ai_back), tint = colors.text)
            }
            Text(
                stringResource(R.string.ai_title), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall, color = colors.text,
            )
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screenEdge),
            verticalArrangement = Arrangement.spacedBy(Spacing.xl),
        ) {
            AiSection(R.string.ai_sorting) {
                SwitchRow(R.string.ai_on, R.string.ai_on_hint, settings.aiOn, true, actions::setAiOn)
                Text(stringResource(R.string.ai_disclosure, ListFormatter.getInstance().format(ui.reach.companies)), Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s), style = MaterialTheme.typography.bodySmall, color = colors.text2)
                ui.reach.builtInLinksADay?.let {
                    Text(stringResource(R.string.ai_built_in, it), Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s), style = MaterialTheme.typography.bodySmall, color = colors.text2)
                }
                SwitchRow(R.string.ai_auto_sort, R.string.ai_auto_sort_hint, settings.aiAutoSort, settings.aiOn, actions::setAutoSort)
                SwitchRow(R.string.ai_reels, R.string.ai_reels_hint, settings.aiSortReels, settings.aiOn, actions::setSortReels)
                Text(
                    when {
                        !settings.aiOn -> stringResource(R.string.ai_status_off)
                        !usable -> stringResource(R.string.ai_status_no_key)
                        else -> stringResource(R.string.ai_status_ready, state.usedToday, settings.aiDailyLimit)
                    },
                    Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (settings.aiOn && !usable) colors.error else colors.text2,
                )
            }

            AiSection(R.string.ai_keys) {
                if (state.keys.isEmpty()) {
                    Text(
                        stringResource(R.string.ai_keys_empty), Modifier.padding(Spacing.l),
                        style = MaterialTheme.typography.bodyMedium, color = colors.text2,
                    )
                }
                state.keys.forEachIndexed { index, key ->
                    KeyRow(
                        key, keyStatus(key, now), first = index == 0, last = index == state.keys.lastIndex,
                        testing = state.testingKey == key.id, anyTesting = state.testingKey != null,
                        result = if (ui.testedKey == key.id) state.testResult else null,
                        modelCount = state.models?.models?.size,
                        actions = actions, resources = resources,
                    )
                }
                AddKeyForm(
                    typed, { typed = it }, actions, adding = ui.adding, testing = state.testingKey == ENTERED, anyTesting = state.testingKey != null,
                    result = if (ui.testedKey == ENTERED) state.testResult else null, modelCount = state.models?.models?.size, resources = resources,
                )
            }

            AiSection(R.string.ai_models) {
                val open = state.modelsOpen
                Row(
                    Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.touchTarget)
                        .clickable(role = Role.Button, onClick = actions::toggleModels)
                        .padding(horizontal = Spacing.l, vertical = Spacing.s),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.l),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.ai_models_title), style = MaterialTheme.typography.bodyLarge, color = colors.text)
                        Text(
                            state.models?.let { stringResource(R.string.ai_models_count, it.models.size) } ?: stringResource(R.string.ai_models_none),
                            style = MaterialTheme.typography.bodySmall, color = colors.text2,
                        )
                    }
                    Icon(if (open) StashistaIcons.ChevronUp else StashistaIcons.ChevronDown, stringResource(if (open) R.string.ai_models_hide else R.string.ai_models_show))
                }
                if (open) ModelsBody(ui, typed, actions)
            }
        }
        SnackbarHost(snackbar)
    }

    ui.confirmDelete?.let { id ->
        val key = state.keys.firstOrNull { it.id == id }
        AlertDialog(
            onDismissRequest = { actions.askDelete(null) },
            title = { Text(stringResource(R.string.ai_delete_title, key?.nickname.orEmpty())) },
            text = { Text(stringResource(R.string.ai_delete_body)) },
            confirmButton = { TextButton({ actions.delete(id) }) { Text(stringResource(R.string.ai_delete), color = colors.error) } },
            dismissButton = { TextButton({ actions.askDelete(null) }) { Text(stringResource(R.string.ai_cancel)) } },
        )
    }
}

@Composable
private fun AiSection(title: Int, content: @Composable () -> Unit) {
    val colors = StashistaTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.text2)
        Surface(Modifier.fillMaxWidth(), shape = StashistaTheme.shapes.card, color = colors.surface, contentColor = colors.text) {
            Column { content() }
        }
    }
}

@Composable
private fun SwitchRow(title: Int, hint: Int, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val colors = StashistaTheme.colors
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.touchTarget)
            .toggleable(checked, enabled, Role.Switch, onValueChange = onChange)
            .padding(horizontal = Spacing.l, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.l),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge, color = if (enabled) colors.text else colors.text2)
            Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = colors.text2)
        }
        Switch(checked, null, enabled = enabled)
    }
}

@Composable
private fun KeyRow(
    key: AiKeyInfo,
    status: KeyStatus,
    first: Boolean,
    last: Boolean,
    testing: Boolean,
    anyTesting: Boolean,
    result: KeyTest?,
    modelCount: Int?,
    actions: AiSettingsActions,
    resources: Resources,
) {
    val colors = StashistaTheme.colors
    val bad = status is KeyStatus.NotWorking || status is KeyStatus.Unreadable
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Icon(StashistaIcons.Key, null, tint = colors.text2)
            Column(Modifier.weight(1f)) {
                Text(key.nickname, style = MaterialTheme.typography.bodyLarge, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.ai_key_ends, key.last4), // only the last 4 characters ever reach the screen
                    style = MaterialTheme.typography.bodySmall, color = colors.text2,
                )
                Text(
                    keyStatusText(resources, status), style = MaterialTheme.typography.bodySmall,
                    color = if (bad) colors.error else colors.text2,
                )
            }
            val enabledLabel = stringResource(R.string.ai_key_enabled, key.nickname)
            Switch(
                key.enabled, { actions.setKeyEnabled(key.id, it) },
                Modifier.semantics { contentDescription = enabledLabel },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ actions.testKey(key.id) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget), enabled = !anyTesting) {
                if (testing) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.ai_testing_saved), Modifier.padding(start = Spacing.s))
                } else {
                    Text(stringResource(R.string.ai_key_test))
                }
            }
            IconButton({ actions.move(key.id, up = true) }, Modifier.defaultMinSize(Spacing.touchTarget, Spacing.touchTarget), enabled = !first) {
                Icon(StashistaIcons.ChevronUp, stringResource(R.string.ai_key_up, key.nickname))
            }
            IconButton({ actions.move(key.id, up = false) }, Modifier.defaultMinSize(Spacing.touchTarget, Spacing.touchTarget), enabled = !last) {
                Icon(StashistaIcons.ChevronDown, stringResource(R.string.ai_key_down, key.nickname))
            }
            IconButton({ actions.askDelete(key.id) }, Modifier.defaultMinSize(Spacing.touchTarget, Spacing.touchTarget)) {
                Icon(StashistaIcons.Delete, stringResource(R.string.ai_key_delete, key.nickname), tint = colors.error)
            }
        }
        result?.let {
            Text(
                keyTestMessage(resources, it, ::formatTime, modelCount), style = MaterialTheme.typography.bodySmall,
                color = if (it is KeyTest.Works) colors.text else colors.error,
            )
        }
    }
}

/**
 * The text of the new key is held by the caller in `remember`: not in saved state, not in the ViewModel. It is cleared as soon as the
 * key is stored. The field is masked until the user asks to see it, and asks for no suggestions or autocorrect.
 */
@Composable
private fun AddKeyForm(
    secret: String,
    onSecret: (String) -> Unit,
    actions: AiSettingsActions,
    adding: Boolean,
    testing: Boolean,
    anyTesting: Boolean,
    result: KeyTest?,
    modelCount: Int?,
    resources: Resources,
) {
    val colors = StashistaTheme.colors
    var nickname by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<KeyProblem?>(null) }
    val uri = LocalUriHandler.current
    Column(Modifier.fillMaxWidth().padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Text(stringResource(R.string.ai_add_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            nickname, { nickname = it.take(40) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.ai_add_name)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, autoCorrectEnabled = false),
            shape = StashistaTheme.shapes.field,
        )
        OutlinedTextField(
            secret, { onSecret(it); problem = null }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.ai_add_key)) }, singleLine = true,
            isError = problem != null,
            supportingText = problem?.let { { Text(keyProblemText(it)) } },
            visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password,
            ),
            shape = StashistaTheme.shapes.field,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ uri.openUri(KEY_PAGE_URL) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.ai_add_get)) }
            TextButton({ reveal = !reveal }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                Text(stringResource(if (reveal) R.string.ai_add_hide else R.string.ai_add_show))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                { problem = keyProblem(secret); if (problem == null) actions.testSecret(secret) },
                Modifier.defaultMinSize(minHeight = Spacing.touchTarget), enabled = !anyTesting && !adding, shape = StashistaTheme.shapes.button,
            ) {
                if (testing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text(stringResource(R.string.ai_add_test))
            }
            Button(
                {
                    val found = keyProblem(secret)
                    problem = found
                    if (found == null) {
                        actions.addKey(nickname, secret, { resources.getString(R.string.ai_key_default, it) }) {
                            onSecret(""); nickname = ""; reveal = false
                        }
                    }
                },
                Modifier.defaultMinSize(minHeight = Spacing.touchTarget), enabled = !adding, shape = StashistaTheme.shapes.button,
            ) { Text(stringResource(R.string.ai_add_save)) }
        }
        if (testing) Text(stringResource(R.string.ai_testing_entered), style = MaterialTheme.typography.bodySmall, color = colors.text2)
        result?.let {
            Text(
                keyTestMessage(resources, it, ::formatTime, modelCount), style = MaterialTheme.typography.bodySmall,
                color = if (it is KeyTest.Works) colors.text else colors.error,
            )
        }
        Text(stringResource(R.string.ai_add_privacy), style = MaterialTheme.typography.bodySmall, color = colors.text2)
    }
}

@Composable
private fun ModelsBody(ui: AiSettingsUi, typed: String, actions: AiSettingsActions) {
    val colors = StashistaTheme.colors
    val state = ui.state
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.l, vertical = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        state.models?.let {
            Text(stringResource(R.string.ai_models_checked, formatTime(it.checkedAt)), style = MaterialTheme.typography.bodySmall, color = colors.text2)
        }
        modelJobs.forEach { job ->
            val chosen = state.settings.aiModels[job]
            val options = modelChoices(state.models?.models.orEmpty(), chosen)
            var menu by remember { mutableStateOf(false) }
            val jobName = stringResource(if (job == AiJob.SORT) R.string.ai_job_sort else R.string.ai_job_price)
            Column {
                OutlinedButton(
                    { menu = true }, Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.touchTarget), shape = StashistaTheme.shapes.button,
                ) {
                    Text(
                        stringResource(R.string.ai_job_choice, jobName, chosen ?: stringResource(R.string.ai_model_auto)),
                        Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Icon(StashistaIcons.ChevronDown, null)
                }
                DropdownMenu(menu, { menu = false }, shape = StashistaTheme.shapes.menu) {
                    options.forEach { model ->
                        DropdownMenuItem(
                            { Text(model ?: stringResource(R.string.ai_model_auto)) },
                            { actions.setModel(job, model); menu = false },
                        )
                    }
                }
            }
        }
        OutlinedButton(
            { actions.refreshModels(typed.trim().ifEmpty { null }) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget),
            enabled = !ui.refreshingModels, shape = StashistaTheme.shapes.button,
        ) {
            if (ui.refreshingModels) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else Text(stringResource(R.string.ai_models_refresh))
        }
    }
}

/** Short date and time in the phone's zone. Tests and screenshots pin the zone to UTC. */
internal fun formatTime(millis: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(millis))

@Composable
private fun keyProblemText(problem: KeyProblem) = stringResource(
    when (problem) {
        KeyProblem.EMPTY -> R.string.ai_problem_empty
        KeyProblem.HAS_SPACES -> R.string.ai_problem_spaces
        KeyProblem.TOO_SHORT -> R.string.ai_problem_short
    },
)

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
    is AiNotice.KeyProblemFound -> r.getString(
        when (notice.problem) {
            KeyProblem.EMPTY -> R.string.ai_problem_empty
            KeyProblem.HAS_SPACES -> R.string.ai_problem_spaces
            KeyProblem.TOO_SHORT -> R.string.ai_problem_short
        },
    )
    is AiNotice.Problem -> failureText(notice.reason)
    is AiNotice.ModelsRefreshed -> r.getQuantityString(R.plurals.ai_notice_models, notice.count, notice.count)
    is AiNotice.ModelsFailed -> r.getString(R.string.ai_notice_models_failed, failureText(notice.reason))
}
