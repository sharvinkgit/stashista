package com.stashista.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.FlowRow
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.Elevation
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme

/** A dialog window around [content]. The panels below are separate so screenshots can draw them without a window. */
@Composable
internal fun StashistaDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        ScaledText { Box(Modifier.padding(horizontal = Spacing.xl)) { content() } }
    }
}

/** Title, scrolling body (200% text still reaches the buttons), Cancel and one confirm button, both 48 dp. */
@Composable
internal fun DialogPanel(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    confirmEnabled: Boolean = true,
    body: @Composable ColumnScope.() -> Unit,
) {
    val colors = StashistaTheme.colors
    Surface(
        modifier.fillMaxWidth(),
        shape = StashistaTheme.shapes.menu,
        color = colors.surface,
        contentColor = colors.text,
        shadowElevation = Elevation.floating,
    ) {
        Column(Modifier.padding(Spacing.xxl), verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
                content = body,
            )
            FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(Spacing.s, Alignment.End), Arrangement.Center) {
                TextButton(onDismiss, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.cancel)) }
                Button(
                    onConfirm,
                    Modifier.defaultMinSize(minHeight = Spacing.touchTarget),
                    enabled = confirmEnabled,
                    shape = StashistaTheme.shapes.button,
                ) { Text(confirmLabel) }
            }
        }
    }
}
