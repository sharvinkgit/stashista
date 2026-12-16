package com.stashista.feature.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Failure
import com.stashista.core.model.FieldType
import com.stashista.core.model.Load
import com.stashista.core.model.PersonalDetails
import com.stashista.core.model.PersonalField
import com.stashista.core.ui.EmptyState
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.failureText

/**
 * The editor is drawn in the page, not in a dialog, so it can be tested and shown without a window. Drafts live in
 * `remember`, never in saved state (SECURITY_PLAN: personal details are never kept outside the encrypted store).
 */
@Composable
internal fun PersonalDetailsPage(
    details: Load<PersonalDetails>,
    problem: Failure?,
    actions: PersonalDetailsActions,
    onBack: () -> Unit,
) {
    val colors = StashistaTheme.colors
    var editing by remember { mutableStateOf<PersonalField?>(null) }
    var deleting by remember { mutableStateOf<PersonalField?>(null) }
    var shown by remember { mutableStateOf(emptySet<Long>()) } // rows the user chose to reveal
    val snackbar = remember { SnackbarHostState() }
    val problemText = problem?.let { failureText(it) }
    LaunchedEffect(problemText) {
        if (problemText != null) {
            snackbar.showSnackbar(problemText)
            actions.problemShown()
        }
    }
    SecureWindow()
    BackHandler { if (editing != null) editing = null else onBack() }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(
            Modifier.fillMaxWidth().padding(start = Spacing.xs, end = Spacing.screenEdge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onBack, Modifier.defaultMinSize(Spacing.touchTarget, Spacing.touchTarget)) {
                Icon(StashistaIcons.Back, stringResource(R.string.personal_back), tint = colors.text)
            }
            Text(
                stringResource(R.string.personal_title), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall, color = colors.text,
            )
        }
        LoadContent(
            details, actions::retry, stringResource(R.string.personal_error),
            isEmpty = { it.fields.isEmpty() && it.unreadable == 0 && editing == null },
            empty = {
                EmptyState(
                    stringResource(R.string.personal_empty_title), stringResource(R.string.personal_empty_body),
                    actionLabel = stringResource(R.string.personal_add),
                    onAction = { editing = newField(emptyList()) },
                )
            },
            Modifier.weight(1f),
        ) { value ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screenEdge),
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                Text(stringResource(R.string.personal_hint), style = MaterialTheme.typography.bodySmall, color = colors.text2)
                if (value.unreadable > 0) {
                    Text(
                        pluralStringResource(R.plurals.personal_unreadable, value.unreadable, value.unreadable),
                        style = MaterialTheme.typography.bodySmall, color = colors.error,
                    )
                }
                editing?.let { draft ->
                    PersonalFieldEditor(
                        draft,
                        onSave = { actions.save(it) { editing = null } },
                        onCancel = { editing = null },
                    )
                }
                value.fields.forEach { field ->
                    if (editing?.id != field.id) {
                        PersonalFieldRow(
                            field, revealed = field.id in shown,
                            onToggle = { shown = if (field.id in shown) shown - field.id else shown + field.id },
                            onEdit = { editing = field },
                            onDelete = { deleting = field },
                        )
                    }
                }
                if (editing == null) {
                    Button(
                        { editing = newField(value.fields) },
                        Modifier.defaultMinSize(minHeight = Spacing.touchTarget),
                        shape = StashistaTheme.shapes.button,
                    ) { Text(stringResource(R.string.personal_add)) }
                }
            }
        }
        SnackbarHost(snackbar)
    }

    deleting?.let { field ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.personal_delete_title, field.label)) },
            text = { Text(stringResource(R.string.personal_delete_body)) },
            confirmButton = {
                TextButton({ actions.delete(field.id); shown = shown - field.id; deleting = null }) {
                    Text(stringResource(R.string.personal_delete), color = StashistaTheme.colors.error)
                }
            },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.personal_cancel)) } },
        )
    }
}

private fun newField(existing: List<PersonalField>): PersonalField {
    val type = suggestNextType(existing)
    return PersonalField(label = if (type == FieldType.TEXT) "" else type.label, value = "", type = type)
}

@Composable
private fun PersonalFieldRow(field: PersonalField, revealed: Boolean, onToggle: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val colors = StashistaTheme.colors
    Surface(Modifier.fillMaxWidth(), shape = StashistaTheme.shapes.card, color = colors.surface, contentColor = colors.text) {
        Row(
            Modifier.padding(start = Spacing.l, top = Spacing.s, bottom = Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Icon(fieldIcon(field.type), null, tint = colors.text2)
            Column(Modifier.weight(1f)) {
                Text(field.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (revealed) field.value else MASK, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onToggle, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                val spoken = stringResource(if (revealed) R.string.personal_hide_field else R.string.personal_show_field, field.label)
                Text(
                    stringResource(if (revealed) R.string.personal_hide else R.string.personal_show),
                    Modifier.semantics { contentDescription = spoken },
                )
            }
            IconButton(onEdit, Modifier.defaultMinSize(Spacing.touchTarget, Spacing.touchTarget)) {
                Icon(StashistaIcons.Edit, stringResource(R.string.personal_edit_field, field.label))
            }
            IconButton(onDelete, Modifier.defaultMinSize(Spacing.touchTarget, Spacing.touchTarget)) {
                Icon(StashistaIcons.Delete, stringResource(R.string.personal_delete_field, field.label), tint = colors.error)
            }
        }
    }
}

/** A form for one field. Shown in the page; [onSave] gets the field as typed, the ViewModel cleans and stores it. */
@Composable
internal fun PersonalFieldEditor(initial: PersonalField, onSave: (PersonalField) -> Unit, onCancel: () -> Unit) {
    val colors = StashistaTheme.colors
    var label by remember(initial) { mutableStateOf(initial.label) }
    var value by remember(initial) { mutableStateOf(initial.value) }
    var type by remember(initial) { mutableStateOf(initial.type) }
    var reveal by remember(initial) { mutableStateOf(initial.id == 0L) } // typing blind is hard; editing starts hidden
    var typeMenu by remember { mutableStateOf(false) }
    var attempted by remember { mutableStateOf(false) }
    val problems = if (attempted) problemsOf(label, value) else emptySet()
    val multiline = isMultiline(type)

    Surface(Modifier.fillMaxWidth(), shape = StashistaTheme.shapes.card, color = colors.surface, contentColor = colors.text) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Text(
                stringResource(if (initial.id == 0L) R.string.personal_add_title else R.string.personal_edit_title),
                Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
            )
            Column {
                OutlinedButton(
                    { typeMenu = true }, Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.touchTarget),
                    shape = StashistaTheme.shapes.button,
                ) {
                    Icon(fieldIcon(type), null)
                    Text(stringResource(R.string.personal_type) + ": " + type.label, Modifier.weight(1f).padding(start = Spacing.s))
                    Icon(StashistaIcons.ChevronDown, null)
                }
                DropdownMenu(typeMenu, { typeMenu = false }, shape = StashistaTheme.shapes.menu) {
                    FieldType.entries.forEach { option ->
                        DropdownMenuItem(
                            { Text(option.label) },
                            {
                                label = labelAfterTypeChange(label, type, option)
                                type = option
                                typeMenu = false
                            },
                            leadingIcon = { Icon(fieldIcon(option), null) },
                        )
                    }
                }
            }
            OutlinedTextField(
                label, { label = it }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.personal_label)) },
                placeholder = { Text(if (type == FieldType.TEXT) stringResource(R.string.personal_label_example) else type.label) },
                singleLine = true,
                isError = FieldProblem.LABEL_MISSING in problems,
                supportingText = if (FieldProblem.LABEL_MISSING in problems) {
                    { Text(stringResource(R.string.personal_label_missing)) }
                } else null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                shape = StashistaTheme.shapes.field,
            )
            OutlinedTextField(
                value, { value = it }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.personal_value)) },
                singleLine = !multiline,
                minLines = if (multiline) 3 else 1,
                maxLines = if (multiline) 6 else 1,
                isError = FieldProblem.VALUE_MISSING in problems,
                supportingText = if (FieldProblem.VALUE_MISSING in problems) {
                    { Text(stringResource(R.string.personal_value_missing)) }
                } else null,
                visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    capitalization = if (type == FieldType.EMAIL || type == FieldType.PHONE || type == FieldType.ZIP) KeyboardCapitalization.None else KeyboardCapitalization.Words,
                    autoCorrectEnabled = false,
                    keyboardType = when (type) {
                        FieldType.EMAIL -> KeyboardType.Email
                        FieldType.PHONE -> KeyboardType.Phone
                        else -> KeyboardType.Text
                    },
                    imeAction = if (multiline) ImeAction.Default else ImeAction.Done,
                ),
                shape = StashistaTheme.shapes.field,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ reveal = !reveal }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                    Text(stringResource(if (reveal) R.string.personal_hide else R.string.personal_show))
                }
                TextButton(onCancel, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.personal_cancel)) }
                Button(
                    {
                        attempted = true
                        if (problemsOf(label, value).isEmpty()) onSave(initial.copy(label = label, value = value, type = type))
                    },
                    Modifier.defaultMinSize(minHeight = Spacing.touchTarget), shape = StashistaTheme.shapes.button,
                ) { Text(stringResource(R.string.personal_save)) }
            }
        }
    }
}

private fun fieldIcon(type: FieldType): ImageVector = when (type) {
    FieldType.NAME, FieldType.FIRST_NAME, FieldType.LAST_NAME -> StashistaIcons.Person
    FieldType.EMAIL -> StashistaIcons.Mail
    FieldType.PHONE -> StashistaIcons.Phone
    FieldType.ADDRESS, FieldType.CITY, FieldType.STATE, FieldType.ZIP, FieldType.COUNTRY -> StashistaIcons.Place
    FieldType.COMPANY -> StashistaIcons.Company
    FieldType.TEXT -> StashistaIcons.Notes
}

/** Blocks screenshots and the recents preview while personal details are on screen (SECURITY_PLAN section on FLAG_SECURE). */
@Composable
private fun SecureWindow() {
    val window = LocalContext.current.findActivity()?.window
    DisposableEffect(window) {
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
