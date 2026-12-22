package com.stashista.core.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.ui.R

/** "All videos ... 90 items". The count is announced when it changes. [onClear] adds "Clear all". */
@Composable
fun HeadingRow(title: String, modifier: Modifier = Modifier, count: String? = null, onClear: (() -> Unit)? = null) {
    val colors = StashistaTheme.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = Sizes.headingRow).padding(horizontal = Spacing.screenEdge),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Text(
            title,
            Modifier.weight(1f).semantics { heading() },
            color = colors.text,
            style = MaterialTheme.typography.titleSmall,
        )
        if (count != null) {
            Text(
                count,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.text2,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (onClear != null) {
            Box(
                Modifier.heightIn(min = Sizes.headingRow).clickable(role = Role.Button, onClick = onClear),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.shell_clear_all),
                    color = colors.primary,
                    style = MaterialTheme.typography.labelMedium,
                    textDecoration = TextDecoration.Underline,
                )
            }
        }
    }
}

/** The top of a page that is not a tab: Back, the title on one line, and [actions] (48 dp each). */
@Composable
fun TitleBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = StashistaTheme.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = Spacing.touchTarget).padding(start = 5.dp, end = Spacing.screenEdge),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTouch(StashistaIcons.Back, stringResource(R.string.shell_back), onBack)
        Text(
            title,
            Modifier.weight(1f).padding(start = 2.dp).semantics { heading() },
            color = colors.text,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

/** A bare icon button, 48 dp, named for TalkBack. */
@Composable
fun IconTouch(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier.size(Spacing.touchTarget).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(Sizes.rowIcon), tint = StashistaTheme.colors.text)
    }
}

/** A phone on its side: too little height to keep anything pinned above a list or under a sheet's content. */
@Composable
fun shortWindow(): Boolean = LocalConfiguration.current.screenHeightDp < 480

/** Search, switch and chips above a list: they stay while it scrolls, unless the window is [short]. */
fun LazyListScope.controlsHeader(short: Boolean, content: @Composable LazyItemScope.() -> Unit) {
    if (short) item(key = "controls", content = content) else stickyHeader(key = "controls", content = { content() })
}
