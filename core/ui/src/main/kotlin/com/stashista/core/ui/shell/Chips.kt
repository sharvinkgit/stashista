package com.stashista.core.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme

/** One sideways-scrolling row of chips that fades out at its end. */
@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fade = Sizes.chipFade.toPx()
                // The fade is at the physical end of the row, so it flips with right-to-left languages.
                val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
                drawRect(
                    Brush.horizontalGradient(
                        if (rtl) listOf(Color.Transparent, Color.Black) else listOf(Color.Black, Color.Transparent),
                        startX = if (rtl) 0f else size.width - fade,
                        endX = if (rtl) fade else size.width,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
            .horizontalScroll(rememberScrollState())
            // Room above and below for the 48 dp touch area of the chips; the scrolling row would cut it off.
            .heightIn(min = Spacing.touchTarget)
            .padding(start = Spacing.screenEdge, end = Sizes.chipFade, top = Sizes.chipGap, bottom = Sizes.chipGap),
        horizontalArrangement = Arrangement.spacedBy(Sizes.chipGap),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Where things come from (All, YouTube, a shop): a full pill. The chosen one is inverted. */
@Composable
fun SourceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val colors = StashistaTheme.colors
    val ink = if (selected) colors.background else colors.text
    Row(
        modifier
            .defaultMinSize(minWidth = Spacing.touchTarget, minHeight = Sizes.sourceChip)
            .clip(CircleShape)
            .background(if (selected) colors.text else colors.surface)
            .border(Sizes.chipLine, if (selected) colors.text else colors.outline, CircleShape)
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = if (icon == null) Sizes.sourceChipAllPadding else Sizes.sourceChipPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Sizes.chipGap, Alignment.CenterHorizontally),
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(Sizes.sourceChipIcon), tint = if (selected) colors.action else colors.primary)
        }
        Text(label, color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/**
 * A sort or filter chip: small corners. Chosen means a soft fill and a brown line.
 *
 * @param selected null for a chip that opens a sheet and is never "chosen"; TalkBack then reads it as a button.
 * @param trailing for example the down arrow of Sort, or the X of a tag.
 * @param spoken replaces the label for TalkBack, for example "Remove tag Food".
 */
@Composable
fun FilterChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    icon: ImageVector? = null,
    count: Int? = null,
    trailing: ImageVector? = null,
    spoken: String? = null,
) {
    val colors = StashistaTheme.colors
    val shape = StashistaTheme.shapes.filter
    val chosen = selected == true
    val ink = if (chosen) colors.text else colors.textSoft
    Row(
        modifier
            .defaultMinSize(minWidth = Spacing.touchTarget, minHeight = Sizes.filterChip)
            .clip(shape)
            .background(if (chosen) colors.container else colors.surface)
            .border(Sizes.chipLine, if (chosen) colors.primary else colors.outline, shape)
            .then(
                if (selected == null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier.selectable(selected, role = Role.Checkbox, onClick = onClick)
                },
            )
            .then(if (spoken == null) Modifier else Modifier.semantics { contentDescription = spoken })
            .padding(start = Sizes.filterChipStartPadding, end = Sizes.filterChipEndPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Sizes.chipGap, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(Sizes.filterChipIcon), tint = ink)
        Text(label, color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        if (count != null) {
            Box(
                Modifier.defaultMinSize(minWidth = Sizes.countBubble).heightIn(min = Sizes.countBubble)
                    .background(colors.action, CircleShape)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) { Text("$count", color = colors.onAction, style = MaterialTheme.typography.labelSmall) }
        }
        if (trailing != null) Icon(trailing, null, Modifier.size(Sizes.filterChipIcon), tint = ink)
    }
}
