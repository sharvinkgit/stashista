package com.stashista.core.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Elevation
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.ui.R

/** As drawn: a warm, soft shadow under the yellow Add. */
private val AddShadow = Shadow(radius = 8.dp, color = Color(0x4DC8780A), offset = DpOffset(0.dp, Elevation.addButton))

/** The four tabs. Add sits between them; it opens a sheet and is not a tab. */
enum class BarTab { HOME, VIDEOS, OTHERS, SHOPPING }

/** Home, Videos, the yellow Add, Others, Shopping. It keeps clear of the system's navigation bar by itself. */
@Composable
fun BottomBar(selected: BarTab?, onSelect: (BarTab) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val colors = StashistaTheme.colors

    @Composable
    fun tab(tab: BarTab, icon: ImageVector, label: Int, cell: Modifier) {
        val chosen = tab == selected
        BarCell(
            icon = icon,
            label = stringResource(label),
            mark = if (chosen) colors.container else Color.Transparent,
            ink = if (chosen) colors.text else colors.text2,
            bold = chosen,
            modifier = cell.selectable(chosen, role = Role.Tab) { onSelect(tab) },
        )
    }

    Column(modifier.fillMaxWidth().background(colors.surface)) {
        HorizontalDivider(thickness = 1.dp, color = colors.line)
        Row(
            Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 3.dp, end = 3.dp, top = 6.dp, bottom = 4.dp)
                .selectableGroup(),
        ) {
            tab(BarTab.HOME, StashistaIcons.Home, R.string.shell_tab_home, Modifier.weight(1f))
            tab(BarTab.VIDEOS, StashistaIcons.YouTube, R.string.shell_tab_videos, Modifier.weight(1f))
            BarCell(
                icon = StashistaIcons.Add,
                label = stringResource(R.string.shell_tab_add),
                mark = colors.action,
                ink = colors.text,
                bold = true,
                raised = true,
                modifier = Modifier.weight(1f).clickable(role = Role.Button, onClick = onAdd),
            )
            tab(BarTab.OTHERS, StashistaIcons.MoreAcross, R.string.shell_tab_others, Modifier.weight(1f))
            tab(BarTab.SHOPPING, StashistaIcons.Products, R.string.shell_tab_shopping, Modifier.weight(1f))
        }
    }
}

@Composable
private fun BarCell(
    icon: ImageVector,
    label: String,
    mark: Color,
    ink: Color,
    bold: Boolean,
    modifier: Modifier,
    raised: Boolean = false,
) {
    val colors = StashistaTheme.colors
    val style = MaterialTheme.typography.labelSmall
    // As drawn, the bar's labels stop growing at 13 dp, so five of them always fit.
    val size = with(LocalDensity.current) { minOf(style.fontSize.toPx(), 13.dp.toPx()).toSp() }
    val shape = if (raised) StashistaTheme.shapes.addButton else RoundedCornerShape(Sizes.barMarkCorner)
    Column(
        modifier.heightIn(min = Spacing.touchTarget),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
    ) {
        Box(
            Modifier
                .size(Sizes.barMarkWidth, Sizes.barMarkHeight)
                .then(if (raised) Modifier.dropShadow(shape, AddShadow) else Modifier)
                .background(mark, shape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(Sizes.barIcon), tint = if (raised) colors.onAction else ink) }
        Text(
            label,
            color = ink,
            style = style.copy(fontSize = size, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal),
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
