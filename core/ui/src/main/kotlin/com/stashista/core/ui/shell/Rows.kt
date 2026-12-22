package com.stashista.core.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme

/** The small grey title above a box ("Easier to see"). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(start = Spacing.xs, end = Spacing.xs, top = Spacing.l, bottom = Sizes.chipGap).semantics { heading() },
        color = StashistaTheme.colors.text2,
        style = MaterialTheme.typography.bodySmall,
    )
}

/** A rounded box that holds rows. Put [BoxDivider] between them. */
@Composable
fun RowBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = StashistaTheme.colors
    val shape = StashistaTheme.shapes.box
    Column(
        modifier.fillMaxWidth().clip(shape).background(colors.surface).border(1.dp, colors.line, shape),
        content = content,
    )
}

/** The line between two rows; it starts where the text does. */
@Composable
fun BoxDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier.padding(start = Sizes.rowLineStart), 1.dp, StashistaTheme.colors.line)
}

/** One row: icon, title, second line, value, and an arrow when it can be tapped. */
@Composable
fun BoxRow(
    title: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    icon: ImageVector? = null,
    second: String? = null,
    value: String? = null,
    minHeight: androidx.compose.ui.unit.Dp = Sizes.settingsRow,
) {
    RowContent(
        title,
        icon,
        second,
        modifier.then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)),
        minHeight,
    ) {
        if (value != null) Text(value, color = StashistaTheme.colors.text2, style = MaterialTheme.typography.bodySmall)
        if (onClick != null) {
            Icon(StashistaIcons.ChevronRight, null, Modifier.size(Sizes.segmentIcon), tint = StashistaTheme.colors.text2)
        }
    }
}

/** A row with an on/off switch; the whole row is the switch. */
@Composable
fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    second: String? = null,
) {
    RowContent(title, icon, second, modifier.toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange), Sizes.settingsRow) {
        val colors = StashistaTheme.colors
        // On: yellow with a brown line and the knob at the right, so colour is not the only sign.
        Box(
            Modifier
                .size(44.dp, 26.dp)
                .background(if (checked) colors.action else colors.background, CircleShape)
                .border(2.dp, if (checked) colors.primary else colors.outline, CircleShape),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier.offset(x = if (checked) 24.dp else 6.dp).size(14.dp)
                    .background(if (checked) colors.onAction else colors.outline, CircleShape),
            )
        }
    }
}

@Composable
private fun RowContent(
    title: String,
    icon: ImageVector?,
    second: String?,
    modifier: Modifier,
    minHeight: androidx.compose.ui.unit.Dp,
    end: @Composable RowScope.() -> Unit,
) {
    val colors = StashistaTheme.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = minHeight).padding(horizontal = Spacing.m, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Sizes.rowGap),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(Sizes.rowIcon), tint = colors.primary)
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.text, style = MaterialTheme.typography.bodyMedium)
            if (second != null) Text(second, color = colors.text2, style = MaterialTheme.typography.bodySmall)
        }
        end()
    }
}
