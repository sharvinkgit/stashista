package com.stashista.feature.add

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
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
                    Text(tag, color = ink, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** The tree with a green tick: "it is saved". */
@Composable
fun SavedMark(modifier: Modifier = Modifier) {
    val colors = StashistaTheme.colors
    val still = StashistaTheme.reduceMotion
    val scale = remember { Animatable(if (still) 1f else 0.6f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy)) }
    Box(modifier.size(112.dp, 104.dp).scale(scale.value)) {
        StashistaLogo(Modifier.align(Alignment.BottomCenter).size(96.dp))
        Box(
            Modifier.align(Alignment.BottomEnd).size(38.dp).background(colors.background, CircleShape).padding(3.dp)
                .background(colors.okFill, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(StashistaIcons.Check, null, Modifier.size(20.dp), tint = colors.background) }
    }
}
