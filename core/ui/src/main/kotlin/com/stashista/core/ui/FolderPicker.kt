package com.stashista.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.ui.shell.AppTextField
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.SearchField

/**
 * What typed text becomes as a new folder path under [parent], or the reason it cannot (PARITY E07).
 * Every layer of the path must be 1 to 40 characters, and the whole path at most 5 levels.
 */
fun newFolderPath(parent: String?, typed: String): Pair<String?, Failure?> {
    val raw = typed.trim()
    val parts = raw.split('/', '\\', '>').map { it.trim() }.filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> null to (if (raw.isEmpty()) Failure.EMPTY_NAME else Failure.INVALID_NAME)
        parts.any { it.length > FolderNormalizer.MAX_SEGMENT_LENGTH } -> null to Failure.NAME_TOO_LONG
        (parent?.split('/')?.size ?: 0) + parts.size > FolderNormalizer.MAX_DEPTH -> null to Failure.TOO_DEEP // normalizePath would cut silently
        else -> {
            val path = FolderNormalizer.normalizePath(listOfNotNull(parent, parts.joinToString("/")).joinToString("/"))
            if (path.isEmpty()) null to Failure.INVALID_NAME else path to null
        }
    }
}

/**
 * Folder tree with a filter box and a "New folder" row. Stateless for the choice: [selected] and
 * [onSelectedChange] belong to the caller. [multi] shows check boxes (add to other folders) and keeps [mainFolder]
 * ticked and fixed; otherwise one folder is chosen. [onCreate] is told the stored spelling of a folder that was not there.
 *
 * shortcut: the tree is always fully open, a very large tree would want expand and collapse.
 */
@Composable
fun FolderPicker(
    folders: List<String>,
    selected: Set<String>,
    onSelectedChange: (Set<String>) -> Unit,
    onCreate: (String) -> Unit,
    modifier: Modifier = Modifier,
    multi: Boolean = false,
    mainFolder: String? = null,
) {
    val colors = StashistaTheme.colors
    val created = remember { mutableStateListOf<String>() }
    var query by rememberSaveable { mutableStateOf("") }
    var typed by rememberSaveable { mutableStateOf("") }
    var failure by rememberSaveable { mutableStateOf<Failure?>(null) }
    var inside by rememberSaveable { mutableStateOf<String?>(null) }

    val all = (folders + created + listOfNotNull(mainFolder)).flatMap { FolderNormalizer.ancestorsAndSelf(it) }
        .distinctBy { it.lowercase() }
        .sortedBy { it.lowercase().replace('/', '\u0000') } // children follow their parent
    val shown = if (query.isBlank()) all else all.filter { it.contains(query.trim(), ignoreCase = true) }

    fun choose(path: String) {
        inside = path
        onSelectedChange(if (!multi) setOf(path) else if (path in selected) selected - path else selected + path)
    }

    fun create() {
        val (path, error) = newFolderPath(inside?.takeIf { it in selected }, typed)
        failure = error
        if (path == null) return
        val existing = all.firstOrNull { it.equals(path, ignoreCase = true) }
        if (existing == null) { created += path; onCreate(path) }
        val target = existing ?: path
        inside = target
        onSelectedChange(if (multi) selected + target else setOf(target))
        typed = ""
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        SearchField(query, { query = it }, stringResource(R.string.picker_filter))
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(shown, key = { it }) { path ->
                val fixed = multi && path.equals(mainFolder, ignoreCase = true)
                val checked = fixed || path in selected
                val depth = if (query.isBlank()) path.count { it == '/' } else 0
                Row(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = Spacing.touchTarget)
                        .toggleable(checked, enabled = !fixed, role = if (multi) Role.Checkbox else Role.RadioButton) { choose(path) }
                        .padding(start = 16.dp * depth),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (multi) Checkbox(checked, null, enabled = !fixed) else RadioButton(checked, null)
                    Column(Modifier.padding(start = Spacing.m)) {
                        Text(
                            if (query.isBlank()) shownFolderName(path, FolderNormalizer.nameOf(path)) else shownFolderPath(path),
                            style = MaterialTheme.typography.bodyLarge, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        if (fixed) Text(stringResource(R.string.picker_main_folder), style = MaterialTheme.typography.bodySmall, color = colors.text2)
                    }
                }
            }
            if (shown.isEmpty()) item { Text(stringResource(R.string.picker_no_match), Modifier.padding(Spacing.l), color = colors.text2) }
        }
        val parent = inside?.takeIf { it in selected }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.Bottom) {
            AppTextField(
                typed, { typed = it; failure = null },
                Modifier.weight(1f),
                label = if (parent == null) stringResource(R.string.picker_new_folder) else stringResource(R.string.picker_new_folder_in, shownFolderPath(parent)),
                error = failure?.let { failureText(it) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { create() }),
            )
            OutlineButton(stringResource(R.string.picker_create), { create() }, small = true)
        }
    }
}

/**
 * [FolderPicker] in a dialog, for "Move to folder" (one choice) and "Add to other folders" ([multi]). [onDone] gets the
 * chosen paths; its button is off while nothing is chosen.
 */
@Composable
fun FolderPickerDialog(
    folders: List<String>,
    multi: Boolean,
    mainFolder: String?,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
    onDone: (Set<String>) -> Unit,
) {
    var chosen by rememberSaveable(stateSaver = listSaver<Set<String>, String>({ it.toList() }, { it.toSet() })) {
        mutableStateOf(emptySet())
    }
    StashistaDialog(onDismiss) {
        DialogPanel(
            stringResource(if (multi) R.string.action_add_to_folders else R.string.action_move),
            stringResource(if (multi) R.string.add_link_add else R.string.picker_move),
            { onDone(chosen) },
            onDismiss,
            confirmEnabled = chosen.isNotEmpty(),
            scroll = false,
        ) {
            FolderPicker(folders, chosen, { chosen = it }, onCreate, Modifier.weight(1f, fill = false), multi, mainFolder)
        }
    }
}
