package com.stashista.feature.browser

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.HistoryEntry
import com.stashista.core.model.Load
import com.stashista.core.ui.EmptyState
import com.stashista.core.ui.LoadContent
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One day of history. [label] is null for today and yesterday, which the screen names itself. */
internal data class HistoryDay(val day: LocalDate, val entries: List<HistoryEntry>)

/** Newest-first entries grouped by local day (v1.2 `groupHistoryByDay`). */
internal fun groupHistoryByDay(entries: List<HistoryEntry>, zone: ZoneId): List<HistoryDay> =
    entries.groupBy { Instant.ofEpochMilli(it.visitedAt).atZone(zone).toLocalDate() }
        .map { (day, list) -> HistoryDay(day, list) }

/**
 * Browsing history by day: Today, Yesterday, then dates (PARITY K14). Tap opens, long press offers Open, Copy link and
 * Delete, the cross deletes one, and Clear history asks first. Titles and addresses came from web pages, so they are
 * shown cleaned and on one line.
 */
@Composable
internal fun HistoryContent(
    history: Load<List<HistoryEntry>>,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onCopy: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onClear: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
    today: LocalDate = LocalDate.now(zone),
) {
    val colors = StashistaTheme.colors
    var confirmClear by remember { mutableStateOf(false) }
    val entries = (history as? Load.Ready)?.value.orEmpty()
    Column(modifier.fillMaxSize().background(colors.background)) {
        Row(
            Modifier.fillMaxWidth().padding(end = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onBack, Modifier.size(Spacing.touchTarget)) {
                Icon(StashistaIcons.Back, stringResource(R.string.history_close), tint = colors.text)
            }
            Text(
                stringResource(R.string.history_title), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall, color = colors.text,
            )
            TextButton({ confirmClear = true }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget), enabled = entries.isNotEmpty()) {
                Text(stringResource(R.string.history_clear))
            }
        }
        LoadContent(
            history, onRetry, stringResource(R.string.history_error),
            isEmpty = { it.isEmpty() },
            empty = {
                EmptyState(
                    stringResource(R.string.history_empty_title), stringResource(R.string.history_empty_body),
                    actionLabel = stringResource(R.string.history_empty_action), onAction = onBack,
                )
            },
            Modifier.weight(1f),
        ) { list ->
            val days = remember(list, zone) { groupHistoryByDay(list, zone) }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.l)) {
                days.forEach { day ->
                    item(key = "day_${day.day}") {
                        Text(
                            dayLabel(day.day, today),
                            Modifier.padding(start = Spacing.screenEdge, end = Spacing.screenEdge, top = Spacing.l, bottom = Spacing.xs)
                                .semantics { heading() },
                            style = MaterialTheme.typography.titleSmall, color = colors.primary,
                        )
                    }
                    items(day.entries, key = { it.id }) { entry ->
                        HistoryRow(entry, zone, { onOpen(entry.url) }, { onCopy(entry.url) }, { onDelete(entry.id) })
                    }
                }
            }
        }
    }
    if (confirmClear) ClearHistoryDialog(onDismiss = { confirmClear = false }, onConfirm = { confirmClear = false; onClear() })
}

/** The question before Clear history. It says that websites opened here are signed out too. */
@Composable
internal fun ClearHistoryDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.history_clear_title)) },
        text = { Text(stringResource(R.string.history_clear_body)) },
        confirmButton = {
            TextButton(onConfirm, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                Text(stringResource(R.string.history_clear_confirm), color = StashistaTheme.colors.error)
            }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun dayLabel(day: LocalDate, today: LocalDate): String = when {
    day == today -> stringResource(R.string.history_today)
    day == today.minusDays(1) -> stringResource(R.string.history_yesterday)
    day.year == today.year -> day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", LocalConfiguration.current.locales[0]))
    else -> day.format(DateTimeFormatter.ofPattern("d MMMM yyyy", LocalConfiguration.current.locales[0]))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryRow(entry: HistoryEntry, zone: ZoneId, onOpen: () -> Unit, onCopy: () -> Unit, onDelete: () -> Unit) {
    val colors = StashistaTheme.colors
    var menuOpen by remember { mutableStateOf(false) }
    val host = remember(entry.url) { AddressInput.displayHost(entry.url) }
    val title = remember(entry.title) { cleanTitle(entry.title) }.ifBlank { host.ifBlank { entry.url } }
    val locale = LocalConfiguration.current.locales[0]
    val time = remember(entry.visitedAt, zone, locale) {
        Instant.ofEpochMilli(entry.visitedAt).atZone(zone).toLocalTime()
            .format(DateTimeFormatter.ofPattern("HH:mm", locale))
    }
    val moreLabel = stringResource(R.string.history_more)
    Box {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(onClick = onOpen, onLongClick = { menuOpen = true }, onLongClickLabel = moreLabel)
                .padding(start = Spacing.screenEdge, top = Spacing.s, bottom = Spacing.s, end = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(entry.url, style = MaterialTheme.typography.bodySmall, color = colors.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(time, Modifier.padding(start = Spacing.s), style = MaterialTheme.typography.labelSmall, color = colors.text2)
            IconButton(onDelete, Modifier.size(Spacing.touchTarget)) {
                Icon(StashistaIcons.Close, stringResource(R.string.history_remove), tint = colors.text2)
            }
        }
        DropdownMenu(menuOpen, { menuOpen = false }, shape = StashistaTheme.shapes.menu) {
            DropdownMenuItem({ Text(stringResource(R.string.history_open)) }, { menuOpen = false; onOpen() })
            DropdownMenuItem({ Text(stringResource(R.string.history_copy)) }, { menuOpen = false; onCopy() })
            DropdownMenuItem(
                { Text(stringResource(R.string.history_delete), color = colors.error) },
                { menuOpen = false; onDelete() },
                leadingIcon = { Icon(StashistaIcons.Delete, null, tint = colors.error) },
            )
        }
    }
}
