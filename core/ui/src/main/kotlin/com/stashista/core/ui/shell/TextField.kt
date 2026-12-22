package com.stashista.core.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme

/**
 * A text field. [label] stands above and is read with the field; [placeholder] shows while it is empty.
 * [error] is shown in red below and announced; [trailing] sits inside the field, for example Paste.
 */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    error: String? = null,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = StashistaTheme.colors
    val style = MaterialTheme.typography.bodyLarge
    val shape = StashistaTheme.shapes.button
    BasicTextField(
        value,
        onValueChange,
        modifier.fillMaxWidth().semantics(mergeDescendants = true) { if (error != null) error(error) },
        singleLine = singleLine,
        textStyle = style.copy(color = colors.text),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
    ) { field -> Decoration(field, value.isEmpty(), label, placeholder, error, trailing) }
}

/** The same field for callers that set the selection, for example a rename that starts with all of it selected. */
@Composable
fun AppTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    error: String? = null,
) {
    val colors = StashistaTheme.colors
    BasicTextField(
        value,
        onValueChange,
        modifier.fillMaxWidth().semantics(mergeDescendants = true) { if (error != null) error(error) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
        cursorBrush = SolidColor(colors.primary),
    ) { field -> Decoration(field, value.text.isEmpty(), label, null, error, null) }
}

@Composable
private fun Decoration(
    field: @Composable () -> Unit,
    empty: Boolean,
    label: String?,
    placeholder: String?,
    error: String?,
    trailing: (@Composable () -> Unit)?,
) {
    val colors = StashistaTheme.colors
    val style = MaterialTheme.typography.bodyLarge
    val shape = StashistaTheme.shapes.button
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        if (label != null) Text(label, color = colors.text2, style = MaterialTheme.typography.bodySmall)
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Spacing.touchTarget)
                .background(colors.surface, shape)
                .border(Sizes.fieldLine, if (error == null) colors.outline else colors.error, shape)
                .padding(start = Spacing.m, end = if (trailing == null) Spacing.m else Sizes.chipGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            Box(Modifier.weight(1f).padding(vertical = 6.dp)) {
                if (empty && placeholder != null) Text(placeholder, color = colors.text2, style = style)
                field()
            }
            trailing?.invoke()
        }
        if (error != null) Text(error, color = colors.error, style = MaterialTheme.typography.bodySmall)
    }
}
