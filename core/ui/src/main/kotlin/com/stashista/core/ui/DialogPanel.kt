package com.stashista.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.Elevation
import androidx.compose.foundation.layout.widthIn
import com.stashista.core.designsystem.Sizes
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme

/** A dialog window around [content]. The panels below are separate so screenshots can draw them without a window. */
@Composable
internal fun StashistaDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        ScaledText { Box(Modifier.padding(horizontal = Spacing.xl)) { content() } }
    }
}

/**
 * Title, body, Cancel and one confirm button, both 48 dp. The body scrolls (200% text still reaches the buttons)
 * unless [scroll] is false, for a body with its own lazy list.
 */
@Composable
internal fun DialogPanel(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    confirmEnabled: Boolean = true,
    scroll: Boolean = true,
    body: @Composable ColumnScope.() -> Unit,
) {
    val colors = StashistaTheme.colors
    Surface(
        modifier.fillMaxWidth().widthIn(max = Sizes.sheetMaxWidth),
        shape = StashistaTheme.shapes.box,
        color = colors.background,
        contentColor = colors.text,
        shadowElevation = Elevation.floating,
    ) {
        Column(Modifier.padding(Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Column(
                Modifier.weight(1f, fill = false).then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
                content = body,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                OutlineButton(stringResource(R.string.cancel), onDismiss, Modifier.weight(1f))
                PrimaryButton(confirmLabel, onConfirm, Modifier.weight(1f), enabled = confirmEnabled)
            }
        }
    }
}
