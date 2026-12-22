package com.stashista.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.ui.shell.TitleBar
import com.stashista.core.ui.shell.ToastHost
import com.stashista.core.ui.shell.ToastMessage

/** A settings page: title bar, a scrolling column no wider than 600 dp, and the toast below it. */
@Composable
internal fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    toast: ToastMessage? = null,
    onToastDone: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    top: @Composable () -> Unit = {}, // stays put above the scrolling part
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).imePadding()) {
        TitleBar(title, onBack, actions = actions)
        top()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(
                    Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = Spacing.screenEdge).padding(bottom = 40.dp),
                    content = content,
                )
            }
            ToastHost(toast, onToastDone, Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.l))
        }
    }
}

/** A plain piece of text inside a box. */
@Composable
internal fun Note(text: String, modifier: Modifier = Modifier, error: Boolean = false) {
    Text(
        text,
        modifier.padding(horizontal = Spacing.m, vertical = Spacing.s),
        style = MaterialTheme.typography.bodySmall,
        color = if (error) StashistaTheme.colors.error else StashistaTheme.colors.text2,
    )
}

/** A question and its answer. */
@Composable
internal fun Answer(question: String, answer: String) {
    val colors = StashistaTheme.colors
    Column(Modifier.padding(top = Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(question, style = MaterialTheme.typography.titleSmall, color = colors.text)
        Text(answer, style = MaterialTheme.typography.bodyMedium, color = colors.text2)
    }
}

/** A yes/no question. A dialog is its own window, so every slot needs the app's text size again. */
@Composable
internal fun ConfirmDialog(
    title: String,
    body: String,
    yes: String,
    no: String,
    onYes: () -> Unit,
    onNo: () -> Unit,
    danger: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onNo,
        title = { ScaledText { Text(title) } },
        text = { ScaledText { Text(body, Modifier.verticalScroll(rememberScrollState())) } },
        confirmButton = {
            ScaledText {
                TextButton(onYes) {
                    if (danger) Text(yes, color = StashistaTheme.colors.error) else Text(yes)
                }
            }
        },
        dismissButton = { ScaledText { TextButton(onNo) { Text(no) } } },
    )
}
