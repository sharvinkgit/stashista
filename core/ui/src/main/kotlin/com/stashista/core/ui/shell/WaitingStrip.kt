package com.stashista.core.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.ProcessingState
import com.stashista.core.ui.R
import com.stashista.core.ui.noticeText
import kotlinx.coroutines.delay

private const val NOTICE_MILLIS = 4_500L

/**
 * The thin strip under the filters: progress, then the last result for 4.5 s, then what is still waiting. Tapping
 * it runs the queue again. Draws nothing when idle. The same texts as the old `ProcessingBanner`.
 */
@Composable
fun WaitingStrip(
    state: ProcessingState,
    waiting: Int,
    onSync: () -> Unit,
    onNoticeTimeout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StashistaTheme.colors
    val notice = state.notice
    val timeout by rememberUpdatedState(onNoticeTimeout)
    LaunchedEffect(notice?.id) {
        if (notice != null) {
            delay(NOTICE_MILLIS)
            timeout()
        }
    }
    val text = when {
        state.running -> stringResource(R.string.banner_running, state.current, state.total)
        notice != null -> noticeText(notice)
        waiting > 0 -> pluralStringResource(R.plurals.banner_waiting, waiting, waiting)
        else -> return
    }
    val retry = stringResource(R.string.banner_tap_to_retry)
    Column(
        modifier
            .fillMaxWidth()
            .padding(start = Spacing.screenEdge, end = Spacing.screenEdge, bottom = Sizes.chipGap)
            .clip(StashistaTheme.shapes.filter)
            .background(colors.container)
            .then(if (state.running) Modifier else Modifier.clickable(onClickLabel = retry, role = Role.Button, onClick = onSync))
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            Modifier.heightIn(min = Spacing.touchTarget).padding(horizontal = Spacing.m, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            Text(text, Modifier.weight(1f), color = colors.onContainer, style = MaterialTheme.typography.bodySmall)
            if (!state.running) {
                Icon(StashistaIcons.Sync, null, Modifier.size(Sizes.segmentIcon), tint = colors.primary)
                Text(stringResource(R.string.banner_sync), color = colors.primary, style = MaterialTheme.typography.labelMedium)
            }
        }
        if (state.running && state.total > 0) {
            LinearProgressIndicator(
                progress = { state.current.coerceAtMost(state.total).toFloat() / state.total },
                Modifier.fillMaxWidth().height(2.dp),
                color = colors.primary,
                trackColor = colors.line,
            )
        }
    }
}
