package com.stashista.core.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.FolderDeleteImpact
import com.stashista.core.model.FolderDeleteMode
import com.stashista.core.model.FolderNormalizer

enum class FolderNameError(@StringRes val message: Int) {
    EMPTY(R.string.folder_err_empty),
    SLASH(R.string.folder_err_slash),
    TOO_LONG(R.string.folder_err_long),
    INVALID(R.string.folder_err_invalid),
    EXISTS(R.string.folder_err_exists),
}

/**
 * Checks one folder name (PARITY D16). [siblings] are the names already next to it; [current] is the folder's own
 * name when renaming, so changing only the letter case is allowed.
 */
fun validateFolderName(raw: String, siblings: Collection<String>, current: String? = null): FolderNameError? {
    val name = raw.trim()
    return when {
        name.isEmpty() -> FolderNameError.EMPTY
        '/' in name || '\\' in name -> FolderNameError.SLASH
        name.length > FolderNormalizer.MAX_SEGMENT_LENGTH -> FolderNameError.TOO_LONG
        FolderNormalizer.normalizeSegment(name).isBlank() -> FolderNameError.INVALID
        else -> {
            val canonical = FolderNormalizer.normalizeSegment(name)
            val taken = siblings.any { !it.equals(current, ignoreCase = true) && (it.equals(name, true) || it.equals(canonical, true)) }
            if (taken) FolderNameError.EXISTS else null
        }
    }
}

/** New folder ([initial] empty) or rename. [parent] null = top level. */
@Composable
fun FolderNameDialog(
    parent: String?,
    siblings: Collection<String>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initial: String = "",
) = StashistaDialog(onDismiss) { FolderNamePanel(parent, siblings, onConfirm, onDismiss, initial) }

@Composable
internal fun FolderNamePanel(
    parent: String?,
    siblings: Collection<String>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initial: String = "",
) {
    val renaming = initial.isNotEmpty()
    // Survives rotation; the whole name is selected so typing replaces it.
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
    }
    var shownError by rememberSaveable { mutableStateOf<FolderNameError?>(null) }
    val focus = androidx.compose.runtime.remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val submit = {
        val error = validateFolderName(field.text, siblings, initial.takeIf { renaming })
        if (error == null) onConfirm(field.text.trim()) else shownError = error
    }
    DialogPanel(
        stringResource(if (renaming) R.string.folder_rename_title else R.string.folder_new_title),
        stringResource(if (renaming) R.string.folder_rename else R.string.folder_create),
        submit, onDismiss,
    ) {
        Text(
            if (parent == null) stringResource(R.string.folder_top_level) else stringResource(R.string.folder_inside, parent),
            style = MaterialTheme.typography.bodyMedium, color = StashistaTheme.colors.text2,
        )
        OutlinedTextField(
            field, { field = it; shownError = null },
            Modifier.fillMaxWidth().focusRequester(focus),
            label = { Text(stringResource(R.string.folder_name_label)) },
            isError = shownError != null,
            supportingText = shownError?.let { e ->
                { Text(if (e == FolderNameError.TOO_LONG) stringResource(e.message, FolderNormalizer.MAX_SEGMENT_LENGTH) else stringResource(e.message)) }
            },
            singleLine = true,
        )
    }
}

/**
 * Delete with the numbers from `deleteImpact` (FIX-21): each link counted once, and links that are only tagged here
 * named apart. "Keep the links" is chosen first.
 */
@Composable
fun FolderDeleteDialog(
    path: String,
    impact: FolderDeleteImpact,
    onConfirm: (FolderDeleteMode) -> Unit,
    onDismiss: () -> Unit,
) = StashistaDialog(onDismiss) { FolderDeletePanel(path, impact, onConfirm, onDismiss) }

@Composable
internal fun FolderDeletePanel(path: String, impact: FolderDeleteImpact, onConfirm: (FolderDeleteMode) -> Unit, onDismiss: () -> Unit) {
    val colors = StashistaTheme.colors
    var mode by rememberSaveable { mutableStateOf(FolderDeleteMode.MOVE_LINKS_TO_PARENT) }
    val folders = pluralStringResource(R.plurals.impact_subfolders, impact.subfolders, impact.subfolders)
    val links = pluralStringResource(R.plurals.impact_links, impact.mainLinks, impact.mainLinks)
    DialogPanel(
        stringResource(R.string.folder_delete_title, FolderNormalizer.nameOf(path)),
        stringResource(R.string.folder_delete_confirm),
        { onConfirm(if (impact.mainLinks == 0) FolderDeleteMode.MOVE_LINKS_TO_PARENT else mode) },
        onDismiss,
    ) {
        Text(
            when {
                impact.subfolders > 0 && impact.mainLinks > 0 -> stringResource(R.string.impact_holds_both, folders, links)
                impact.mainLinks > 0 -> stringResource(R.string.impact_holds_links, links)
                impact.subfolders > 0 -> stringResource(R.string.impact_holds_folders, folders)
                else -> stringResource(R.string.impact_empty)
            },
            style = MaterialTheme.typography.bodyLarge, color = colors.text,
        )
        if (impact.taggedOnlyLinks > 0) {
            Text(
                pluralStringResource(R.plurals.impact_tag_only, impact.taggedOnlyLinks, impact.taggedOnlyLinks),
                style = MaterialTheme.typography.bodyMedium, color = colors.text2,
            )
        }
        if (impact.mainLinks > 0) {
            Column(Modifier.selectableGroup()) {
                ModeRow(mode == FolderDeleteMode.MOVE_LINKS_TO_PARENT, stringResource(R.string.delete_keep_links), stringResource(R.string.delete_keep_links_hint)) {
                    mode = FolderDeleteMode.MOVE_LINKS_TO_PARENT
                }
                ModeRow(
                    mode == FolderDeleteMode.DELETE_LINKS, stringResource(R.string.delete_with_links),
                    pluralStringResource(R.plurals.delete_with_links_hint, impact.mainLinks, impact.mainLinks),
                ) { mode = FolderDeleteMode.DELETE_LINKS }
            }
        }
    }
}

@Composable
private fun ModeRow(selected: Boolean, label: String, hint: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.touchTarget)
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, null)
        Column(Modifier.padding(start = Spacing.m)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = StashistaTheme.colors.text)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = StashistaTheme.colors.text2)
        }
    }
}
