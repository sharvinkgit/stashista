package com.stashista.feature.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.ui.shell.TitleBar
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A title bar over a lazy column no wider than 600 dp, with [bottom] held below it. */
@Composable
internal fun Page(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    top: @Composable () -> Unit = {},
    bottom: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxSize().background(StashistaTheme.colors.background)
            .windowInsetsPadding(WindowInsets.statusBars).imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TitleBar(title, onBack, actions = actions)
        top()
        LazyColumn(Modifier.weight(1f).widthIn(max = 600.dp).fillMaxWidth(), contentPadding = PaddingValues(bottom = 40.dp), content = content)
        bottom()
    }
}

/** One full-width block of a page. */
internal fun Modifier.block() = fillMaxWidth().padding(horizontal = Spacing.screenEdge, vertical = Spacing.xs)

@Composable
internal fun Note(
    text: String,
    modifier: Modifier = Modifier,
    error: Boolean = false,
    announce: Boolean = error,
    padded: Boolean = true,
) {
    val placed = if (padded) modifier.block() else modifier
    Text(
        text,
        if (announce) placed.semantics { liveRegion = LiveRegionMode.Polite } else placed,
        color = if (error) StashistaTheme.colors.error else StashistaTheme.colors.text2,
        style = MaterialTheme.typography.bodySmall,
    )
}

/** A row that is one check box for TalkBack. */
@Composable
internal fun CheckRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    second: String? = null,
    indent: Dp = 0.dp,
) {
    Row(
        modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = Spacing.touchTarget).padding(start = Spacing.screenEdge + indent, end = Spacing.screenEdge),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Checkbox(checked, null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = StashistaTheme.colors.text)
            if (second != null) Note(second, padded = false)
        }
    }
}

/** The text of a row in a list; tapping it does [onClick]. */
@Composable
internal fun TwoLines(title: String, second: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Box(modifier.then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))) {
        Column(Modifier.heightIn(min = Spacing.touchTarget).padding(vertical = Spacing.s), verticalArrangement = Arrangement.Center) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = StashistaTheme.colors.text)
            Text(second, style = MaterialTheme.typography.bodySmall, color = StashistaTheme.colors.text2)
        }
    }
}

/** A write or a slow read: one at a time, and a storage error sets [failed] instead of closing the app. */
internal class Work(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    operator fun invoke(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        failed = false
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
            } finally {
                busy = false
            }
        }
    }
}

@Composable
internal fun rememberWork(): Work {
    val scope = rememberCoroutineScope()
    return remember(scope) { Work(scope) }
}

/** "2026-12-22" as the phone writes dates. */
internal fun shownDate(day: String): String = try {
    LocalDate.parse(day).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
} catch (e: DateTimeParseException) {
    day
}
