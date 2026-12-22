package com.stashista.core.ui

import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedVisibility
import com.stashista.core.designsystem.Motion
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Failure
import com.stashista.core.model.Load
import com.stashista.core.ui.shell.StateMessage
import kotlinx.coroutines.delay

/**
 * Shows one [Load]: loading blocks, [empty] when [isEmpty], an error with Retry, or [content]. An error stays inside
 * its own screen (DESIGN.md section 8).
 */
@Composable
fun <T> LoadContent(
    load: Load<T>,
    onRetry: () -> Unit,
    errorTitle: String,
    isEmpty: (T) -> Boolean,
    empty: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    Box(modifier) {
        when (load) {
            Load.Loading -> LoadingBlocks()
            is Load.Failed -> ErrorState(errorTitle, load.reason, onRetry)
            is Load.Ready -> if (isEmpty(load.value)) empty() else content(load.value)
        }
    }
}

/** Grey tiles in the final layout. They appear after [delayMillis], so a fast load never flashes them. */
@Composable
fun LoadingBlocks(modifier: Modifier = Modifier, delayMillis: Long = 150) {
    var shown by remember { mutableStateOf(delayMillis <= 0) }
    LaunchedEffect(delayMillis) {
        if (!shown) {
            delay(delayMillis)
            shown = true
        }
    }
    val colors = StashistaTheme.colors
    val loading = stringResource(R.string.state_loading)
    // Not the default, which also grows the box and ignores the in-app "Less motion".
    AnimatedVisibility(shown, modifier, enter = fadeIn(Motion.spec(Motion.TAB)), exit = fadeOut(Motion.spec(Motion.TAB))) {
        Column(
            Modifier.fillMaxWidth().padding(Spacing.screenEdge).semantics { contentDescription = loading },
            verticalArrangement = Arrangement.spacedBy(Spacing.gridGap),
        ) {
            repeat(2) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.gridGap)) {
                    repeat(3) {
                        Box(
                            Modifier.weight(1f).aspectRatio(0.8f).clip(StashistaTheme.shapes.tile).background(colors.surfaceHigh),
                        )
                    }
                }
            }
        }
    }
}

/** Title, one or two sentences, one button (docs/REDESIGN.md section 4). Never an empty screen without a next step. */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) = StateMessage(title, body, modifier.fillMaxSize(), actionLabel, onAction)

/** "[title]" then the words for [reason], and Try again. The text comes from [failureText]. */
@Composable
fun ErrorState(
    title: String,
    reason: Failure,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryLabel: String = stringResource(R.string.state_retry),
) = StateMessage(title, failureText(reason), modifier.fillMaxSize(), retryLabel, onRetry, announce = true)
