package com.stashista.core.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.stashista.core.designsystem.Motion

/**
 * Switches a list when its filter or sort changes (D27): the old list fades out in 150 ms, the new one fades in over
 * 350 ms with a 12 dp slide; with reduced motion it is a 100 ms fade. [key] is the filter, not the data: the content
 * reads fresh data itself, so a live change does not animate.
 */
@Composable
fun <K> FilteredContent(key: K, modifier: Modifier = Modifier, content: @Composable (K) -> Unit) {
    val spec = Motion.filter()
    AnimatedContent(key, modifier, transitionSpec = { spec }, label = "filter") { content(it) }
}
