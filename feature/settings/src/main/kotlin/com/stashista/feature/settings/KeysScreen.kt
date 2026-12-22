package com.stashista.feature.settings

import android.content.res.Resources
import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiKeyChoice
import com.stashista.core.model.AiKeyInfo
import com.stashista.core.model.KeyTest
import com.stashista.core.model.mayUseAi
import com.stashista.core.model.recognise
import com.stashista.core.ui.SecureWindow
import com.stashista.core.ui.shell.AppTextField
import com.stashista.core.ui.shell.BoxDivider
import com.stashista.core.ui.shell.BoxRow
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.RowBox
import com.stashista.core.ui.shell.SectionLabel
import com.stashista.core.ui.shell.SheetChoice
import com.stashista.core.ui.shell.ToastMessage

/** The hidden page for a person's own AI keys. */
@Composable
internal fun KeysPage(
    ui: AiSettingsUi,
    notice: AiNotice?,
    actions: AiSettingsActions,
    onBack: () -> Unit,
    clock: () -> Long = System::currentTimeMillis,
) {
    KeysContent(ui, rememberNow(ui.state.keys, clock), notice, actions, onBack)
}

/** The page without its services, so tests can feed it any state. */
@Composable
internal fun KeysContent(ui: AiSettingsUi, now: Long, notice: AiNotice?, actions: AiSettingsActions, onBack: () -> Unit) {
    val resources = LocalContext.current.resources
    val state = ui.state
    SecureWindow() // the key field: no screenshots (SECURITY_PLAN 6)
    // What is being typed lives in memory only: never in saved state, never in the ViewModel.
    var typed by remember { mutableStateOf("") }
    var replacing by remember { mutableStateOf<Long?>(null) }
    val replaced = state.keys.firstOrNull { it.id == replacing }
    val toast = remember(notice) { notice?.let { ToastMessage(aiNoticeText(resources, it)) } }

    SettingsPage(stringResource(R.string.keys_title), onBack, toast, actions::noticeShown) {
        RowBox(Modifier.padding(top = Spacing.m)) {
            if (state.keys.isEmpty()) Note(stringResource(R.string.ai_keys_empty))
            state.keys.forEachIndexed { index, key ->
                if (index > 0) BoxDivider()
                KeyRow(
                    ui, key, keyStatus(key, now), first = index == 0, last = index == state.keys.lastIndex,
                    onReplace = { replacing = key.id }, actions = actions, resources = resources,
                )
            }
        }
        SectionLabel(
            if (replaced == null) stringResource(R.string.keys_add) else stringResource(R.string.keys_replace, replaced.nickname),
        )
        KeyForm(ui, typed, { typed = it }, replaced, { replacing = null }, actions, resources)
        SectionLabel(stringResource(R.string.ai_models))
        RowBox {
            BoxRow(
                stringResource(R.string.ai_models_title), onClick = actions::toggleModels,
                second = state.models?.let { stringResource(R.string.ai_models_count, it.models.size) }
                    ?: stringResource(R.string.ai_models_none),
                value = stringResource(if (state.modelsOpen) R.string.ai_models_hide else R.string.ai_models_show),
            )
            if (state.modelsOpen) {
                // The list is read from Groq, so a typed key of another company is never sent there.
                val groqKey = typed.trim().takeIf { ui.choices.recognise(it)?.id == "groq" }
                ModelsBody(ui, groqKey, actions)
            }
        }
    }

    ui.confirmDelete?.let { id ->
        val key = state.keys.firstOrNull { it.id == id }
        ConfirmDialog(
            title = stringResource(R.string.ai_delete_title, key?.nickname.orEmpty()),
            body = stringResource(R.string.ai_delete_body),
            yes = stringResource(R.string.ai_delete),
            no = stringResource(R.string.ai_cancel),
            onYes = { actions.delete(id) },
            onNo = { actions.askDelete(null) },
            danger = true,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyRow(
    ui: AiSettingsUi,
    key: AiKeyInfo,
    status: KeyStatus,
    first: Boolean,
    last: Boolean,
    onReplace: () -> Unit,
    actions: AiSettingsActions,
    resources: Resources,
) {
    val colors = StashistaTheme.colors
    val state = ui.state
    val choice = ui.choices.firstOrNull { it.id == key.provider }
    val testing = state.testingKey == key.id
    val bad = status is KeyStatus.NotWorking || status is KeyStatus.Unreadable
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.m, vertical = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Icon(StashistaIcons.Key, null, tint = colors.primary)
            Column(Modifier.weight(1f)) {
                Text(key.nickname, style = MaterialTheme.typography.bodyMedium, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // Nothing of the key itself is shown.
                Text(
                    stringResource(R.string.keys_saved, choice?.name ?: key.provider),
                    style = MaterialTheme.typography.bodySmall, color = colors.text2,
                )
                Text(
                    keyStatusText(resources, status), style = MaterialTheme.typography.bodySmall,
                    color = if (bad) colors.error else colors.text2,
                )
            }
            val enabledLabel = stringResource(R.string.ai_key_enabled, key.nickname)
            Switch(key.enabled, { actions.setKeyEnabled(key.id, it) }, Modifier.semantics { contentDescription = enabledLabel })
        }
        if (choice != null && !ui.allows(key)) {
            val missing = choice.companies.filterNot { state.settings.mayUseAi(listOf(it)) }
            Text(
                stringResource(R.string.keys_not_allowed, ListFormatter.getInstance().format(missing)),
                style = MaterialTheme.typography.bodySmall, color = colors.error,
            )
            TextButton({ actions.allowCompanies(missing, true) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                Text(stringResource(R.string.keys_allow))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), itemVerticalAlignment = Alignment.CenterVertically) {
            TextButton({ actions.testKey(key.id) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget), enabled = state.testingKey == null) {
                if (testing) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.ai_testing_saved), Modifier.padding(start = Spacing.s))
                } else {
                    Text(stringResource(R.string.ai_key_test))
                }
            }
            val replaceLabel = stringResource(R.string.keys_replace_spoken, key.nickname)
            TextButton(onReplace, Modifier.defaultMinSize(minHeight = Spacing.touchTarget).semantics { contentDescription = replaceLabel }) {
                Text(stringResource(R.string.keys_replace_button))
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
        if (ui.testedKey == key.id) state.testResult?.let { TestResult(it, key.provider, ui, resources) }
    }
}

@Composable
private fun TestResult(result: KeyTest, provider: String?, ui: AiSettingsUi, resources: Resources) {
    Text(
        keyTestMessage(resources, result, ::formatTime, ui.state.models?.models?.size.takeIf { provider == "groq" }),
        style = MaterialTheme.typography.bodySmall,
        color = if (result is KeyTest.Works) StashistaTheme.colors.text else StashistaTheme.colors.error,
    )
}

private enum class AccountProblem { COMPANY, ACCOUNT }

/** A new key: masked, no suggestions. The company comes from the key's shape where that is certain, else the person says. */
@Composable
private fun KeyForm(
    ui: AiSettingsUi,
    secret: String,
    onSecret: (String) -> Unit,
    replaced: AiKeyInfo?,
    onStopReplacing: () -> Unit,
    actions: AiSettingsActions,
    resources: Resources,
) {
    val colors = StashistaTheme.colors
    val state = ui.state
    var nickname by remember(replaced?.id) { mutableStateOf(replaced?.nickname.orEmpty()) }
    var picked by remember(replaced?.id) { mutableStateOf(replaced?.provider) }
    var account by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<KeyProblem?>(null) }
    var missing by remember { mutableStateOf<AccountProblem?>(null) }
    var asking by remember { mutableStateOf<AiKeyChoice?>(null) } // consent for this company, before saving
    val uri = LocalUriHandler.current
    val found = ui.choices.recognise(secret)
    val choice = found ?: ui.choices.firstOrNull { it.id == picked }

    fun checked(): AiKeyChoice? {
        problem = keyProblem(secret)
        missing = when {
            choice == null -> AccountProblem.COMPANY
            choice.needsAccount && (account.isBlank() || !account.trim().all { it.isLetterOrDigit() }) -> AccountProblem.ACCOUNT
            else -> null
        }
        return choice.takeIf { problem == null && missing == null }
    }
    fun save(company: AiKeyChoice) =
        actions.addKey(nickname, company.secret(secret, account), { resources.getString(R.string.ai_key_default, it) }, company.id, replaced?.id) {
            onSecret(""); nickname = ""; picked = null; account = ""; reveal = false
            onStopReplacing()
        }

    RowBox {
        Column(Modifier.fillMaxWidth().padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            AppTextField(
                nickname, { nickname = it.take(40) }, label = stringResource(R.string.ai_add_name),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, autoCorrectEnabled = false),
            )
            AppTextField(
                secret, { onSecret(it); problem = null }, label = stringResource(R.string.ai_add_key),
                error = problem?.let { stringResource(keyProblemText(it)) },
                visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password,
                ),
                trailing = {
                    TextButton({ reveal = !reveal }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                        Text(stringResource(if (reveal) R.string.ai_add_hide else R.string.ai_add_show))
                    }
                },
            )
            if (found != null) {
                Text(stringResource(R.string.keys_company_found, found.name), style = MaterialTheme.typography.bodySmall, color = colors.text2)
            } else {
                Column(Modifier.selectableGroup()) {
                    Text(
                        stringResource(R.string.keys_company), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.bodySmall, color = colors.text2,
                    )
                    ui.choices.forEach { c -> SheetChoice(c.name, { picked = c.id; missing = null }, selected = picked == c.id) }
                    if (missing == AccountProblem.COMPANY) Note(stringResource(R.string.keys_company_missing), error = true)
                }
            }
            if (choice?.needsAccount == true) {
                AppTextField(
                    account, { account = it; missing = null }, label = stringResource(R.string.keys_account),
                    error = if (missing == AccountProblem.ACCOUNT) stringResource(R.string.keys_account_missing) else null,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                )
            }
            if (choice != null) {
                TextButton({ uri.openUri(choice.keyPageUrl) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                    Text(stringResource(R.string.ai_add_get))
                }
            }
            val testing = state.testingKey == ENTERED
            OutlineButton(
                stringResource(R.string.ai_add_test),
                { checked()?.let { actions.testSecret(it.secret(secret, account), it.id) } },
                Modifier.fillMaxWidth(), enabled = state.testingKey == null && !ui.adding,
            )
            PrimaryButton(
                stringResource(R.string.ai_add_save),
                { checked()?.let { if (state.settings.mayUseAi(it.companies)) save(it) else asking = it } },
                Modifier.fillMaxWidth(), enabled = !ui.adding,
            )
            if (replaced != null) {
                TextButton(onStopReplacing, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.ai_cancel)) }
            }
            if (testing) Text(stringResource(R.string.ai_testing_entered), style = MaterialTheme.typography.bodySmall, color = colors.text2)
            if (ui.testedKey == ENTERED) state.testResult?.let { TestResult(it, choice?.id, ui, resources) }
            Text(stringResource(R.string.ai_add_privacy), style = MaterialTheme.typography.bodySmall, color = colors.text2)
        }
    }

    asking?.let { company ->
        val names = ListFormatter.getInstance().format(company.companies)
        ConfirmDialog(
            title = stringResource(R.string.keys_send_title, names),
            body = consentText(stringResource(R.string.ai_consent_body, names), company.companies, listOf(company), LocalContext.current.resources),
            yes = stringResource(R.string.ai_consent_yes),
            no = stringResource(R.string.ai_cancel),
            onYes = { asking = null; actions.allowCompanies(company.companies, true); save(company) },
            onNo = { asking = null },
        )
    }
}

/** The model for each job (v1.2 Groq key settings). */
@Composable
private fun ModelsBody(ui: AiSettingsUi, typed: String?, actions: AiSettingsActions) {
    val colors = StashistaTheme.colors
    val state = ui.state
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.m, vertical = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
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
                        Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Icon(StashistaIcons.ChevronDown, null)
                }
                DropdownMenu(menu, { menu = false }, shape = StashistaTheme.shapes.menu) {
                    options.forEach { model ->
                        DropdownMenuItem(
                            { ScaledText { Text(model ?: stringResource(R.string.ai_model_auto)) } },
                            { actions.setModel(job, model); menu = false },
                        )
                    }
                }
            }
        }
        OutlinedButton(
            { actions.refreshModels(typed) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget),
            enabled = !ui.refreshingModels, shape = StashistaTheme.shapes.button,
        ) {
            if (ui.refreshingModels) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            else Text(stringResource(R.string.ai_models_refresh))
        }
    }
}
