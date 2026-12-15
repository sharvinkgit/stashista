package com.stashista.feature.folders

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.model.FolderDeleteImpact
import com.stashista.core.model.FolderDeleteMode
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.FolderTree
import com.stashista.core.ui.FolderAction
import com.stashista.core.ui.FolderDeleteDialog
import com.stashista.core.ui.FolderNameDialog
import com.stashista.core.ui.FolderPicker

internal fun String.parentOf(): String? = substringBeforeLast('/', "").ifEmpty { null }
internal fun String.nameOf(): String = substringAfterLast('/')

/** Names that already sit next to a new or renamed folder under [parent] (null = top level). */
internal fun siblingNames(tree: FolderTree?, parent: String?): List<String> =
    tree?.nodes.orEmpty().filter { it.path.parentOf().equals(parent, ignoreCase = true) }.map { it.path.nameOf() }

/**
 * The dialog behind one folder action. [path] is the folder the action is for; for NEW_SUBFOLDER an empty [path]
 * means the top level. Each callback is told what the user decided; the screen does the change.
 */
@Composable
internal fun FolderActionDialog(
    kind: FolderAction,
    path: String,
    tree: FolderTree?,
    folders: List<String>,
    loadImpact: suspend (String) -> FolderDeleteImpact,
    onCreate: (parent: String?, name: String) -> Unit,
    onRename: (path: String, name: String) -> Unit,
    onMove: (path: String, parent: String?) -> Unit,
    onDelete: (path: String, mode: FolderDeleteMode) -> Unit,
    onDismiss: () -> Unit,
) {
    when (kind) {
        FolderAction.NEW_SUBFOLDER -> {
            val parent = path.ifEmpty { null }
            FolderNameDialog(parent, siblingNames(tree, parent), { onCreate(parent, it); onDismiss() }, onDismiss)
        }
        FolderAction.RENAME -> FolderNameDialog(
            path.parentOf(), siblingNames(tree, path.parentOf()), { onRename(path, it); onDismiss() }, onDismiss,
            initial = path.nameOf(),
        )
        FolderAction.MOVE -> MoveDialog(path, folders, { onMove(path, it); onDismiss() }, onDismiss)
        FolderAction.DELETE -> {
            val impact by produceState<FolderDeleteImpact?>(null, path) { value = loadImpact(path) }
            impact?.let { FolderDeleteDialog(path, it, { mode -> onDelete(path, mode); onDismiss() }, onDismiss) }
        }
    }
}

/** D12: pick the new parent; a folder cannot go into itself or below itself. */
@Composable
private fun MoveDialog(path: String, folders: List<String>, onMove: (String?) -> Unit, onDismiss: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(emptySet<String>()) }
    val targets = remember(path, folders) {
        folders.filterNot { it.equals(path, true) || it.startsWith("$path/", ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.folders_move_title, FolderNormalizer.nameOf(path))) },
        text = {
            Column {
                if (path.contains('/')) {
                    TextButton({ onMove(null) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                        Text(stringResource(R.string.folders_move_top))
                    }
                }
                FolderPicker(targets, chosen, { chosen = it }, onCreate = {}, modifier = Modifier.heightIn(max = 360.dp))
            }
        },
        confirmButton = {
            TextButton({ chosen.firstOrNull()?.let(onMove) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget), enabled = chosen.isNotEmpty()) {
                Text(stringResource(R.string.folders_move_confirm))
            }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.folders_cancel)) }
        },
    )
}

/** Pick the folder for Move (one) or Add to other folders (several) from the link menu. */
@Composable
internal fun LinkFolderDialog(multi: Boolean, folders: List<String>, mainFolder: String?, onDismiss: () -> Unit, onDone: (Set<String>) -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(emptySet<String>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (multi) R.string.folders_tags_title else R.string.folders_move_title_link)) },
        text = {
            FolderPicker(
                folders, chosen, { chosen = it }, onCreate = {}, modifier = Modifier.heightIn(max = 400.dp),
                multi = multi, mainFolder = mainFolder.takeIf { multi },
            )
        },
        confirmButton = {
            TextButton({ onDone(chosen) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget), enabled = chosen.isNotEmpty()) {
                Text(stringResource(if (multi) R.string.folders_tags_confirm else R.string.folders_move_confirm))
            }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.folders_cancel)) }
        },
    )
}

@Composable
internal fun FolderNotice.text(): String {
    val reason = failure?.let { com.stashista.core.ui.failureText(it) }.orEmpty()
    return when (kind) {
        NoticeKind.ORGANIZED -> organizedText(result ?: com.stashista.core.model.OrganizeState())
        NoticeKind.CREATED -> stringResource(R.string.folders_notice_created, name)
        NoticeKind.RENAMED -> stringResource(R.string.folders_notice_renamed, name)
        NoticeKind.MOVED -> stringResource(R.string.folders_notice_moved, name)
        NoticeKind.DELETED -> stringResource(R.string.folders_notice_deleted, name)
        NoticeKind.CREATE_FAILED -> stringResource(R.string.folders_notice_create_failed, reason)
        NoticeKind.RENAME_FAILED -> stringResource(R.string.folders_notice_rename_failed, reason)
        NoticeKind.MOVE_FAILED -> stringResource(R.string.folders_notice_move_failed, reason)
        NoticeKind.DELETE_FAILED -> stringResource(R.string.folders_notice_delete_failed, reason)
        NoticeKind.AI_OFF -> stringResource(R.string.folders_notice_ai_off)
        NoticeKind.BUSY -> stringResource(R.string.folders_notice_busy)
        NoticeKind.NOTHING -> stringResource(R.string.folders_notice_nothing)
    }.trim()
}

/** The open folder dialog, kept over rotation (D17). */
@androidx.compose.runtime.Stable
internal class FolderDialogState(kind: FolderAction? = null, path: String = "") {
    var kind by mutableStateOf(kind)
        private set
    var path by mutableStateOf(path)
        private set

    fun open(kind: FolderAction, path: String) { this.kind = kind; this.path = path }
    fun close() { kind = null }

    companion object {
        val Saver = androidx.compose.runtime.saveable.listSaver<FolderDialogState, String>(
            save = { listOf(it.kind?.name.orEmpty(), it.path) },
            restore = { FolderDialogState(FolderAction.entries.firstOrNull { e -> e.name == it[0] }, it[1]) },
        )
    }
}

@Composable
internal fun rememberFolderDialogState(): FolderDialogState = rememberSaveable(saver = FolderDialogState.Saver) { FolderDialogState() }

/** Shows [notice] and [problem] as one snackbar at a time, then tells the view model they were shown. */
@Composable
internal fun NoticeHost(
    notice: FolderNotice?,
    problem: com.stashista.core.model.Failure?,
    onNoticeShown: () -> Unit,
    onProblemShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val noticeText = notice?.text()
    val problemText = problem?.let { com.stashista.core.ui.failureText(it) }
    androidx.compose.runtime.LaunchedEffect(noticeText) {
        if (noticeText != null) { snackbar.showSnackbar(noticeText); onNoticeShown() }
    }
    androidx.compose.runtime.LaunchedEffect(problemText) {
        if (problemText != null) { snackbar.showSnackbar(problemText); onProblemShown() }
    }
    androidx.compose.material3.SnackbarHost(snackbar, modifier)
}

/** J08, in v1.2's words (AiOrganizer.bulkMessage). */
@Composable
private fun organizedText(r: com.stashista.core.model.OrganizeState): String {
    val summary = if (r.placed > 0) pluralStringResource(R.plurals.folders_organized_added, r.placed, r.placed) else stringResource(R.string.folders_organized_well)
    return when {
        r.total == 0 -> stringResource(R.string.folders_organized_none)
        r.stop != null -> stringResource(R.string.folders_organized_ai_unavailable, summary)
        !r.usedAi && r.placed > 0 -> stringResource(R.string.folders_organized_rules, summary)
        !r.usedAi -> pluralStringResource(R.plurals.folders_organized_turn_on, r.total, r.total)
        else -> summary
    }
}

/** Calls [onFinished] with the last state when a run goes from running to done (J08). */
@Composable
internal fun OrganizeResultEffect(state: com.stashista.core.model.OrganizeState, onFinished: (com.stashista.core.model.OrganizeState) -> Unit) {
    var was by remember { mutableStateOf(state.running) }
    androidx.compose.runtime.LaunchedEffect(state.running) {
        if (was && !state.running) onFinished(state)
        was = state.running
    }
}

/** D23 for a page: [path] after [from] was renamed to [to]. The folder itself or any folder below it moves along. */
internal fun followRename(path: String, from: String, to: String): String = when {
    path.equals(from, ignoreCase = true) -> to
    path.startsWith("$from/", ignoreCase = true) -> to + path.substring(from.length)
    else -> path
}
