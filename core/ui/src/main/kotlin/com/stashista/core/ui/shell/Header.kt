package com.stashista.core.ui.shell

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Motion
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaLogo
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.ui.R

/**
 * Logo, app name, Settings, Refresh and your picture. It scrolls away: put it in an `item {}` of the screen's list,
 * and the search, switch and chips below it in one `stickyHeader {}` with the page colour behind them.
 *
 * @param picture drawn inside the yellow ring, 26 dp.
 */
@Composable
fun AppHeader(
    onSettings: () -> Unit,
    onRefresh: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
    refreshing: Boolean = false,
    cartCount: Int? = null, // null = no cart button
    onCart: () -> Unit = {},
    picture: @Composable () -> Unit = {
        Icon(StashistaIcons.Person, null, Modifier.size(Sizes.headerIcon), tint = StashistaTheme.colors.text)
    },
) {
    val colors = StashistaTheme.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = Sizes.header).padding(start = Spacing.screenEdge, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StashistaLogo(Modifier.size(Sizes.logo))
        Text(
            stringResource(R.string.app_name),
            Modifier.weight(1f).padding(start = Spacing.s),
            color = colors.text,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (cartCount != null) {
            HeaderButton(pluralStringResource(R.plurals.shell_cart, cartCount, cartCount), onCart) {
                Icon(StashistaIcons.Cart, null, Modifier.size(Sizes.headerIcon), tint = colors.text)
                if (cartCount > 0) {
                    Text(
                        "${cartCount.coerceAtMost(99)}",
                        Modifier.align(Alignment.TopEnd).padding(end = 6.dp).clearAndSetSemantics {}
                            .background(colors.action, CircleShape).padding(horizontal = 4.dp),
                        color = colors.onAction,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
            }
        }
        HeaderButton(stringResource(R.string.shell_settings), onSettings) {
            Icon(StashistaIcons.Settings, null, Modifier.size(Sizes.headerIcon), tint = colors.text)
        }
        val busy = stringResource(R.string.shell_refreshing)
        HeaderButton(stringResource(R.string.shell_refresh), onRefresh, if (refreshing) busy else null) {
            Icon(
                StashistaIcons.Refresh,
                null,
                Modifier.size(Sizes.headerIcon).then(if (refreshing && !StashistaTheme.reduceMotion) spinning() else Modifier),
                tint = colors.text,
            )
        }
        HeaderButton(stringResource(R.string.shell_profile), onProfile) {
            Box(
                Modifier.size(Sizes.avatar).border(Sizes.avatarRing, colors.action, CircleShape).clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) { picture() }
        }
    }
}

/** 48 dp wide; drawn as high as the header, and Compose widens the touch area to 48 dp above and below. */
@Composable
private fun HeaderButton(label: String, onClick: () -> Unit, state: String? = null, content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier
            .width(Spacing.touchTarget)
            .heightIn(min = Sizes.header)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                if (state != null) stateDescription = state
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun spinning(): Modifier {
    val turn by rememberInfiniteTransition(label = "refresh").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(Motion.REFRESH_TURN, easing = LinearEasing)),
        label = "turn",
    )
    return Modifier.rotate(turn)
}
