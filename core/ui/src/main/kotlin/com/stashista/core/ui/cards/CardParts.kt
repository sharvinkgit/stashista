package com.stashista.core.ui.cards

import com.stashista.core.ui.shownTag
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Elevation
import com.stashista.core.designsystem.Motion
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.StashistaType
import com.stashista.core.ui.R
import kotlinx.coroutines.delay

/**
 * The yellow ring around a new item: it holds, fades, and is gone after 2.4 s. With reduced motion it stays still for
 * as long. [onEnd] lets the list forget the item is new, so scrolling back does not ring it again.
 */
@Composable
fun Modifier.newItemGlow(on: Boolean, onEnd: () -> Unit = {}): Modifier {
    if (!on) return this
    val colors = StashistaTheme.colors
    val still = StashistaTheme.reduceMotion
    val alpha = remember { Animatable(1f) }
    val end by rememberUpdatedState(onEnd)
    LaunchedEffect(still) {
        if (still) {
            delay(Motion.GLOW.toLong())
            alpha.snapTo(0f)
        } else {
            val hold = Motion.GLOW * 6 / 10
            alpha.animateTo(0f, tween(Motion.GLOW - hold, delayMillis = hold, easing = LinearEasing))
        }
        end()
    }
    return drawBehind {
        fun ring(from: Float, width: Float, color: Color) {
            val out = from + width / 2
            drawRoundRect(
                color = color,
                topLeft = Offset(-out, -out),
                size = Size(size.width + 2 * out, size.height + 2 * out),
                cornerRadius = CornerRadius(13.dp.toPx() + out),
                alpha = alpha.value,
                style = Stroke(width),
            )
        }
        ring(0f, 3.dp.toPx(), colors.action)
        ring(3.dp.toPx(), 4.dp.toPx(), colors.container)
    }
}

/**
 * The box of a card or row. It is one TalkBack stop: [spoken] is read, [actions] are its menu, and nothing inside is
 * read on its own, so [content] may hold its own touch targets.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CardBox(
    spoken: String,
    actions: List<CustomAccessibilityAction>,
    onOpen: () -> Unit,
    onOptions: () -> Unit,
    selected: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = StashistaTheme.colors
    val shape = StashistaTheme.shapes.card
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val selectedText = stringResource(R.string.card_selected)
    Box(
        modifier
            .shadow(Elevation.card, shape, ambientColor = colors.primary, spotColor = colors.primary)
            .clip(shape)
            .background(if (selected) colors.container else if (pressed) colors.pressed else colors.surface)
            .border(Sizes.cardLine, if (selected) colors.primary else colors.line, shape)
            .combinedClickable(
                interactionSource = press,
                indication = ripple(),
                onClickLabel = stringResource(R.string.card_open),
                onLongClickLabel = stringResource(R.string.card_options),
                onLongClick = onOptions,
                onClick = onOpen,
            )
            .semantics {
                contentDescription = spoken
                customActions = actions
                if (selected) stateDescription = selectedText
            },
        propagateMinConstraints = true,
    ) {
        Box(Modifier.clearAndSetSemantics {}, propagateMinConstraints = true) { content() }
    }
}

/** Open, Options, Favourite and one action per tag. */
@Composable
internal fun cardActions(
    favourite: Boolean,
    tags: List<String>,
    onOpen: () -> Unit,
    onOptions: () -> Unit,
    onFavourite: () -> Unit,
    onTag: (String) -> Unit,
): List<CustomAccessibilityAction> {
    fun action(label: String, run: () -> Unit) = CustomAccessibilityAction(label) { run(); true }
    return listOf(
        action(stringResource(R.string.card_open), onOpen),
        action(stringResource(R.string.card_options), onOptions),
        action(stringResource(if (favourite) R.string.card_favourite_remove else R.string.card_favourite_add), onFavourite),
    ) + tags.map { tag -> action(stringResource(R.string.card_show_tag, shownTag(tag))) { onTag(tag) } }
}

/** "tags Food, Snack and Diwali", or null without tags. */
@Composable
internal fun spokenTags(tags: List<String>): String? {
    if (tags.isEmpty()) return null
    val words = tags.map { shownTag(it) }
    val joined = if (words.size == 1) words[0]
    else stringResource(R.string.card_and, words.dropLast(1).joinToString(", "), words.last())
    return stringResource(R.string.card_tags_spoken, joined)
}

/** Up to two tags, then "+2" for the rest. */
@Composable
internal fun TagRow(tags: List<String>, onTag: (String) -> Unit, modifier: Modifier = Modifier) {
    if (tags.isEmpty()) return
    // Compose would widen a small target to 48 dp, which here would swallow half the card. Tags get 24 dp.
    val phone = LocalViewConfiguration.current
    val small = remember(phone) {
        object : ViewConfiguration by phone {
            override val minimumTouchTargetSize = DpSize(Sizes.tagTouch, Sizes.tagTouch)
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides small) {
        FlowRow(
            modifier,
            horizontalArrangement = Arrangement.spacedBy(Sizes.tagGap),
            verticalArrangement = Arrangement.spacedBy(Sizes.tagGap),
        ) {
            tags.take(2).forEach { Tag(shownTag(it), Modifier.clickable { onTag(it) }) }
            if (tags.size > 2) Tag("+${tags.size - 2}")
        }
    }
}

@Composable
private fun Tag(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        Modifier
            .clip(RoundedCornerShape(Sizes.tagCorner))
            .then(modifier)
            .background(StashistaTheme.colors.container)
            .padding(horizontal = Sizes.tagPadding),
        style = StashistaType.tag,
        color = StashistaTheme.colors.textSoft,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A 44 dp target in a card's corner holding the drawn heart. The line stays brown, so yellow is never the only sign. */
@Composable
internal fun Heart(favourite: Boolean, onClick: () -> Unit, end: Int, bottom: Int, modifier: Modifier = Modifier) {
    val colors = StashistaTheme.colors
    Box(modifier.size(Sizes.heartTouch).clickable(onClick = onClick), contentAlignment = Alignment.BottomEnd) {
        Box(Modifier.padding(end = end.dp, bottom = bottom.dp).size(Sizes.heart)) {
            if (favourite) Icon(StashistaIcons.HeartFilled, null, Modifier.size(Sizes.heart), tint = colors.heart)
            Icon(StashistaIcons.Heart, null, Modifier.size(Sizes.heart), tint = colors.primary)
        }
    }
}
