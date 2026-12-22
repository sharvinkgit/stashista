package com.stashista.core.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.SourceAbility

/** D28. Each part opens that folder; the bar scrolls to the end so the current folder is always in view. */
@Composable
fun Breadcrumb(path: String, onOpen: (String?) -> Unit, modifier: Modifier = Modifier) {
    val colors = StashistaTheme.colors
    val scroll = rememberScrollState()
    LaunchedEffect(path) { scroll.scrollTo(scroll.maxValue) }
    val parts = path.split('/')
    Row(modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        TextButton({ onOpen(null) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.browse_folders), maxLines = 1) }
        parts.forEachIndexed { i, part ->
            val name = shownFolderName(parts.take(i + 1).joinToString("/"), part)
            Icon(StashistaIcons.ChevronRight, null, Modifier.size(16.dp), tint = colors.text2)
            if (i == parts.lastIndex) {
                Text(name, Modifier.padding(horizontal = Spacing.s).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.text, maxLines = 1)
            } else {
                TextButton({ onOpen(parts.take(i + 1).joinToString("/")) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(name, maxLines = 1) }
            }
        }
    }
}

/** D29. The page's more menu: what shows follows the source's abilities. Delete leaves the page (the screen does that). */
enum class FolderPageAction { ORGANIZE, SEND_TO_AI, NEW_SUBFOLDER, RENAME, DELETE }

fun folderPageActionsFor(abilities: Set<SourceAbility>): List<FolderPageAction> = buildList {
    if (SourceAbility.ORGANIZE in abilities) { add(FolderPageAction.ORGANIZE); add(FolderPageAction.SEND_TO_AI) }
    if (SourceAbility.EDIT_FOLDERS in abilities) { add(FolderPageAction.NEW_SUBFOLDER); add(FolderPageAction.RENAME); add(FolderPageAction.DELETE) }
}
