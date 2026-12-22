package com.stashista.core.ui.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Motion
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme

data class Segment(val label: String, val icon: ImageVector)

/**
 * The switch under the search field. It fills the width; every part has an icon and a label. When a label does not
 * fit beside its icon (large text), it goes under it instead of being cut.
 */
@Composable
fun SegmentSwitch(segments: List<Segment>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = StashistaTheme.colors
    val shape = RoundedCornerShape(Sizes.segmentCorner)
    Row(
        modifier
            .fillMaxWidth()
            // Room below, or the chips under it take part of each button's 48 dp.
            .padding(start = Spacing.screenEdge, end = Spacing.screenEdge, bottom = Sizes.chipGap)
            .background(colors.track, StashistaTheme.shapes.field)
            .padding(Sizes.segmentPadding)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Sizes.segmentPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        segments.forEachIndexed { index, segment ->
            val chosen = index == selected
            val fill by animateColorAsState(
                if (chosen) colors.trackSelected else Color.Transparent,
                Motion.spec(Motion.SWITCH),
                label = "segment",
            )
            val ink = if (chosen) colors.text else colors.textSoft
            FlowRow(
                Modifier
                    .weight(1f)
                    .then(if (chosen) Modifier.shadow(1.dp, shape) else Modifier)
                    .background(fill, shape)
                    .selectable(chosen, role = Role.Tab) { onSelect(index) }
                    .heightIn(min = Sizes.segment)
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(Sizes.chipGap, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(segment.icon, null, Modifier.size(Sizes.segmentIcon).align(Alignment.CenterVertically), tint = ink)
                Text(
                    segment.label,
                    Modifier.align(Alignment.CenterVertically),
                    color = ink,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
