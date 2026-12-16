package com.stashista.core.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Failure
import com.stashista.core.model.Load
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
    AnimatedVisibility(shown, modifier) {
        Column(
            Modifier.fillMaxWidth().padding(Spacing.screenEdge).semantics { contentDescription = "Loading" },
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

/** Title, one or two sentences, one button (DESIGN.md section 8). Never an empty screen without a next step. */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) = Message(title, body, actionLabel, onAction, modifier)

/** "[title]" then the words for [reason], and Try again. The text comes from [failureText]. */
@Composable
fun ErrorState(
    title: String,
    reason: Failure,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryLabel: String = "Try again",
) = Message(title, failureText(reason), retryLabel, onRetry, modifier, announce = true)

@Composable
private fun Message(
    title: String,
    body: String,
    actionLabel: String?,
    onAction: () -> Unit,
    modifier: Modifier,
    announce: Boolean = false,
) {
    val colors = StashistaTheme.colors
    Column(
        modifier.fillMaxSize().padding(Spacing.xxl).let { if (announce) it.semantics { liveRegion = LiveRegionMode.Polite } else it },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterVertically),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = colors.text, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyLarge, color = colors.text2, textAlign = TextAlign.Center)
        if (actionLabel != null) {
            Button(onAction, Modifier.padding(top = Spacing.s).defaultMinSize(minWidth = 160.dp, minHeight = Spacing.touchTarget), shape = StashistaTheme.shapes.button) {
                Text(actionLabel)
            }
        }
    }
}

