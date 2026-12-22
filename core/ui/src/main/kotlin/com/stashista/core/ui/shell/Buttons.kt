package com.stashista.core.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme

/** The yellow button. [small] is the short one inside a field or a row (Paste); it still takes a 48 dp touch. */
@Composable
fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    small: Boolean = false,
) {
    val colors = StashistaTheme.colors
    ShellButton(label, onClick, modifier, enabled, icon, small, colors.action, colors.onAction, Color.Transparent)
}

/** The line button: "Open", "Edit profile"; with [danger], red, for deleting. */
@Composable
fun OutlineButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    small: Boolean = false,
    danger: Boolean = false,
) {
    val colors = StashistaTheme.colors
    val ink = if (danger) colors.error else colors.text
    ShellButton(label, onClick, modifier, enabled, icon, small, Color.Transparent, ink, if (danger) colors.error else colors.outline)
}

@Composable
private fun ShellButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    icon: ImageVector?,
    small: Boolean,
    fill: Color,
    ink: Color,
    line: Color,
) {
    val shape = StashistaTheme.shapes.button
    Row(
        modifier
            .defaultMinSize(minWidth = if (small) Spacing.touchTarget else 160.dp, minHeight = if (small) Sizes.sourceChip else Sizes.button)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .background(fill)
            .border(Sizes.chipLine, line, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (small) Spacing.m else Spacing.l, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Sizes.chipGap, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(Sizes.segmentIcon), tint = ink)
        Text(
            label,
            color = ink,
            style = if (small) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
        )
    }
}
