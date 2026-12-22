package com.stashista.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.ProcessingNotice
import com.stashista.core.model.ProcessingState

private const val NOTICE_MILLIS = 4_500L
private const val TITLE_CUT = 60

/**
 * Progress while the queue runs ("Processing 3/7..."), the last result for 4.5 s, then the count of links still
 * waiting. Tapping the banner (or Sync) runs the queue again; it does nothing while running. Draws nothing when idle.
 * [onNoticeTimeout] is called once per notice when its time is up, so the owner can clear it.
 */
@Composable
fun ProcessingBanner(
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
            kotlinx.coroutines.delay(NOTICE_MILLIS)
            timeout()
        }
    }
    val text = when {
        state.running -> stringResource(R.string.banner_running, state.current, state.total)
        notice != null -> noticeText(notice)
        waiting > 0 -> pluralStringResource(R.plurals.banner_waiting, waiting, waiting)
        else -> return
    }
    val canSync = !state.running
    Surface(
        modifier.fillMaxWidth().padding(horizontal = Spacing.screenEdge),
        shape = StashistaTheme.shapes.card,
        color = colors.container,
        contentColor = colors.onContainer,
    ) {
        Column(
            Modifier
                .semantics { liveRegion = LiveRegionMode.Polite }
                .then(if (canSync) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.banner_tap_to_retry), onClick = onSync) else Modifier)
                .defaultMinSize(minHeight = Spacing.touchTarget)
                .padding(horizontal = Spacing.l, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (canSync) {
                    Icon(StashistaIcons.Sync, null, Modifier.size(Spacing.icon))
                    Text(stringResource(R.string.banner_sync), style = MaterialTheme.typography.labelLarge)
                }
            }
            if (state.running && state.total > 0) {
                LinearProgressIndicator(
                    progress = { state.current.coerceAtMost(state.total).toFloat() / state.total },
                    Modifier.fillMaxWidth(),
                    color = colors.primary,
                    trackColor = colors.line,
                )
            }
        }
    }
}

@Composable
internal fun noticeText(notice: ProcessingNotice): String = when (notice) {
    is ProcessingNotice.Done -> when {
        notice.stillWaiting > 0 -> stringResource(R.string.banner_done_partial, notice.saved, notice.saved + notice.stillWaiting, notice.stillWaiting)
        notice.saved == 0 -> stringResource(R.string.banner_none)
        else -> pluralStringResource(R.plurals.banner_done, notice.saved, notice.saved)
    }
    is ProcessingNotice.AlreadySaved -> stringResource(R.string.banner_already_saved, notice.title.take(TITLE_CUT))
    is ProcessingNotice.Stopped -> stringResource(R.string.banner_stopped, failureText(notice.reason))
}
