package com.stashista.feature.add

import com.stashista.core.ui.shownTag
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.stashista.core.designsystem.Motion
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaLogo
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.LinkItem
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.Shelves
import com.stashista.core.model.shelf.TagHints
import com.stashista.core.model.shelf.TagNames

/* The parts the Add sheet and the share card both use. */

/** [suggested] come from the words of the thing, [common] are the person's most used tags on the same shelf. */
data class TagSuggestions(val suggested: List<String>, val common: List<String>)

private val WORD_BREAKS = Regex("""[^\p{L}\p{M}\p{N}]+""")

/** Reads the whole library: call it off the main thread. */
fun suggestTags(shelf: Shelf, text: String, library: List<LinkItem>, common: Int = 5): TagSuggestions {
    val used = library.asSequence().filter { Shelves.of(it) == shelf }.flatMap { TagNames.of(it) }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        .distinctBy { it.lowercase() }
    val words = text.take(5_000).lowercase().split(WORD_BREAKS).toSet()
    val named = used.filter { it.lowercase() in words || "${it.lowercase()}s" in words }
    val suggested = (TagHints.forText(shelf, text).map { hint -> used.firstOrNull { it.equals(hint, ignoreCase = true) } ?: hint } + named)
        .distinctBy { it.lowercase() }.take(4)
    return TagSuggestions(suggested, used.filter { tag -> suggested.none { it.equals(tag, ignoreCase = true) } }.take(common))
}

/** Tag pills; a chosen one is yellow with a tick. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagChips(tags: List<String>, chosen: Collection<String>, onToggle: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = StashistaTheme.colors
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Sizes.chipGap)) {
        tags.forEach { tag ->
            val on = tag in chosen
            Box(
                Modifier.toggleable(on, role = Role.Checkbox) { onToggle(tag) }.minimumInteractiveComponentSize(),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier
                        .defaultMinSize(minWidth = Spacing.touchTarget, minHeight = Sizes.sourceChip)
                        .clip(CircleShape)
                        .background(if (on) colors.action else colors.surface)
                        .border(Sizes.chipLine, if (on) colors.primary else colors.outline, CircleShape)
                        .padding(horizontal = Spacing.m),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Sizes.chipGap, Alignment.CenterHorizontally),
                ) {
                    val ink = if (on) colors.onAction else colors.text
                    if (on) Icon(StashistaIcons.Check, null, Modifier.size(Sizes.filterChipIcon), tint = ink)
                    Text(shownTag(tag), color = ink, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

private const val SAVED_END = Motion.TICK_DELAY + Motion.TICK_POP
private val FallEasing = CubicBezierEasing(0.5f, 0f, 0.8f, 0.5f)

/**
 * The tree with a green tick: "it is saved". [thumbnail] falls into the tree, the tree squeezes, then the tick pops;
 * with reduced motion the end state is there at once. All of it runs in the layer phase and takes no touches.
 */
@Composable
fun SavedMark(modifier: Modifier = Modifier, thumbnail: (@Composable () -> Unit)? = null) {
    val colors = StashistaTheme.colors
    val still = StashistaTheme.reduceMotion
    // Milliseconds since the start, read only inside graphicsLayer.
    val time = remember { Animatable(if (still) SAVED_END.toFloat() else 0f) }
    LaunchedEffect(still) {
        if (still) {
            time.snapTo(SAVED_END.toFloat())
        } else {
            time.animateTo(SAVED_END.toFloat(), tween((SAVED_END - time.value).toInt(), easing = LinearEasing))
        }
    }
    Box(modifier.size(112.dp, 104.dp)) {
        StashistaLogo(
            Modifier.align(Alignment.BottomCenter).size(96.dp).graphicsLayer {
                val x = ((time.value - Motion.SQUEEZE_DELAY) / Motion.SQUEEZE).coerceIn(0f, 1f)
                scaleX = keyframe(x, 1.13f, 0.95f)
                scaleY = keyframe(x, 0.9f, 1.07f)
            },
        )
        if (thumbnail != null && !still) {
            Box(
                Modifier.align(Alignment.TopCenter).offset(y = (-28).dp).size(60.dp)
                    .graphicsLayer {
                        val x = (time.value / Motion.DROP).coerceIn(0f, 1f)
                        val fallen = FallEasing.transform(x)
                        translationY = lerp(-26f, 58f, fallen).dp.toPx()
                        scaleX = lerp(1.05f, 0.2f, fallen)
                        scaleY = scaleX
                        alpha = if (x < 0.25f) x / 0.25f else (1f - x) / 0.75f
                        shadowElevation = 4.dp.toPx()
                        shape = RoundedCornerShape(13.dp)
                        clip = true
                    }
                    .clearAndSetSemantics { testTag = "saved-thumbnail" },
                propagateMinConstraints = true,
            ) { thumbnail() }
        }
        Box(
            Modifier.align(Alignment.BottomEnd).size(38.dp)
                .graphicsLayer {
                    val x = ((time.value - Motion.TICK_DELAY) / Motion.TICK_POP).coerceIn(0f, 1f)
                    scaleX = Motion.Easing.transform(x)
                    scaleY = scaleX
                }
                .testTag("saved-tick")
                .background(colors.background, CircleShape).padding(3.dp)
                .background(colors.okFill, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(StashistaIcons.Check, null, Modifier.size(20.dp), tint = colors.background) }
    }
}

/** The squeeze: 1 at the start, [first] at 35%, [second] at 65%, 1 at the end. */
private fun keyframe(x: Float, first: Float, second: Float): Float = when {
    x < 0.35f -> lerp(1f, first, x / 0.35f)
    x < 0.65f -> lerp(first, second, (x - 0.35f) / 0.3f)
    else -> lerp(second, 1f, (x - 0.65f) / 0.35f)
}
