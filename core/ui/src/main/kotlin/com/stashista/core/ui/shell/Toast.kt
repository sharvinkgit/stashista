package com.stashista.core.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Motion
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import kotlinx.coroutines.delay

/** One message, with at most one button ("Undo", "View cart"). A new object is a new toast, even with the same words. */
class ToastMessage(val text: String, val actionLabel: String? = null, val onAction: () -> Unit = {})

/**
 * Shows [toast] above the bottom bar for 2 s, or 6 s with a button (longer if the phone asks), then calls
 * [onDone] so the owner can drop it.
 */
@Composable
fun ToastHost(toast: ToastMessage?, onDone: () -> Unit, modifier: Modifier = Modifier) {
    var last by remember { mutableStateOf(toast) }
    if (toast != null) last = toast
    val accessibility = LocalAccessibilityManager.current
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(toast) {
        if (toast == null) return@LaunchedEffect
        val button = toast.actionLabel != null
        val base = if (button) Motion.TOAST_WITH_BUTTON.toLong() else Motion.TOAST_SHORT.toLong()
        delay(accessibility?.calculateRecommendedTimeoutMillis(base, containsText = true, containsControls = button) ?: base)
        done()
    }
    AnimatedVisibility(
        toast != null,
        modifier,
        enter = fadeIn(Motion.spec(Motion.TOAST_FADE)),
        exit = fadeOut(Motion.spec(Motion.TOAST_FADE)),
    ) {
        last?.let { shown -> Toast(shown, onAction = { shown.onAction(); done() }) }
    }
}

/** The dark (in dark mode: light) pill itself. */
@Composable
internal fun Toast(toast: ToastMessage, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val colors = StashistaTheme.colors
    Row(
        modifier
            .padding(horizontal = Spacing.screenEdge)
            .background(colors.text, StashistaTheme.shapes.field)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(start = Spacing.l, end = if (toast.actionLabel == null) Spacing.l else Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        Text(
            toast.text,
            Modifier.weight(1f, fill = false).padding(vertical = 10.dp),
            color = colors.background,
            style = MaterialTheme.typography.labelLarge,
        )
        if (toast.actionLabel != null) {
            Box(
                Modifier
                    .heightIn(min = Sizes.button)
                    .clickable(role = Role.Button, onClick = onAction)
                    .padding(horizontal = Spacing.m),
                contentAlignment = Alignment.Center,
            ) { Text(toast.actionLabel, color = colors.inversePrimary, style = MaterialTheme.typography.labelLarge) }
        }
    }
}
