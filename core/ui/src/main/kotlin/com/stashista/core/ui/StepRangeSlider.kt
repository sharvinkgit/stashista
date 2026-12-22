package com.stashista.core.ui

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.RangeSliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.tabular
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.StepRange
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

enum class RangeKind { PRICE, FOLLOWERS }

/** What the screen owns: the live range (labels follow at once) and the filter call 150 ms after the last move. */
@Stable
class StepRangeState internal constructor(initial: StepRange) {
    var range by mutableStateOf(initial)
    internal var sent = initial

    fun reset() { range = range.reset() }
}

/**
 * Keeps one [StepRangeState] for a screen. [onFilter] runs [FILTER_DELAY_MILLIS] after the last change. When [stops]
 * change (links changed) the values are kept, not the positions ([StepRange.withStops]).
 */
@Composable
fun rememberStepRangeState(stops: List<Double>, onFilter: (StepRange) -> Unit): StepRangeState {
    val state = remember { StepRangeState(StepRange(stops)) }
    val latest by rememberUpdatedState(onFilter)
    LaunchedEffect(stops) { if (state.range.stops != stops) state.range = state.range.withStops(stops) }
    LaunchedEffect(state.range) {
        if (state.range != state.sent) {
            kotlinx.coroutines.delay(FILTER_DELAY_MILLIS)
            state.sent = state.range
            latest(state.range)
        }
    }
    return state
}

const val FILTER_DELAY_MILLIS = 150L
private const val HAPTIC_GAP_NANOS = 40_000_000L
private const val BIG_STEP = 5
private val Target = Spacing.touchTarget
private val LabelGap = Spacing.m
private val HandleRadius = 9.dp
private val CompactHeight = 25.dp
private val CompactReach = 15.dp // half of Target less HandleRadius

/**
 * The price or follower panel: kept label, the slider, Reset, Done and, with more than one currency, a currency
 * button (cycles to the next). Stateless; [onRangeChange] fires on every move, so debounce the filter with
 * [rememberStepRangeState].
 */
@Composable
fun StepRangePanel(
    range: StepRange,
    kind: RangeKind,
    onRangeChange: (StepRange) -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    currency: String? = null,
    currencies: List<String> = emptyList(),
    onCurrency: (String) -> Unit = {},
) {
    val colors = StashistaTheme.colors
    val kept = if (kind == RangeKind.PRICE) PriceDisplay.priceLabel(range, currency) else PriceDisplay.followerLabel(range)
    Column(
        modifier
            .fillMaxWidth()
            .clip(StashistaTheme.shapes.card)
            .background(colors.surface)
            .border(1.dp, colors.line, StashistaTheme.shapes.card)
            .padding(horizontal = Spacing.l, vertical = Spacing.m),
    ) {
        Text(
            if (kind == RangeKind.PRICE) "Showing prices" else "Showing followers",
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.bodySmall,
            color = colors.text2,
        )
        Text(
            kept,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleMedium.tabular(),
            color = colors.text,
        )
        StepRangeSlider(range, kind, onRangeChange, currency = currency, onReset = onReset)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (kind == RangeKind.PRICE && currencies.size > 1 && currency != null) {
                TextButton(
                    { onCurrency(currencies[(currencies.indexOf(currency) + 1) % currencies.size]) },
                    Modifier
                        .defaultMinSize(Target, Target)
                        .semantics { contentDescription = "Currency, $currency. Tap to switch" },
                    shape = StashistaTheme.shapes.button,
                ) { Text(currency, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            Box(Modifier.weight(1f))
            TextButton({ onReset() }, Modifier.defaultMinSize(Target, Target), enabled = !range.isFull, shape = StashistaTheme.shapes.button) { Text("Reset") }
            TextButton({ onDone() }, Modifier.defaultMinSize(Target, Target), shape = StashistaTheme.shapes.button) { Text("Done") }
        }
    }
}

/**
 * Two handles over stop indexes, so every stop is equally wide. Built on Material [RangeSlider] with `steps` set so
 * it snaps to stops, TalkBack steps one stop and arrow keys work; our own track and handles replace the dots.
 * Handles stay one stop apart: the moving one stops, it does not push the other.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StepRangeSlider(
    range: StepRange,
    kind: RangeKind,
    onRangeChange: (StepRange) -> Unit,
    modifier: Modifier = Modifier,
    currency: String? = null,
    onReset: () -> Unit = {},
    compact: Boolean = false, // Theva's price box: thin line, small handles, no labels of its own
) {
    val haptic = LocalHapticFeedback.current
    val sliderState = remember(range.stops.size) {
        RangeSliderState(range.low.toFloat(), range.high.toFloat(), range.stops.size - 2, 0f..range.stops.lastIndex.toFloat())
    }
    // Values set from code (reset, new stops) move the handles without a tick.
    if (sliderState.startValue != range.low.toFloat()) sliderState.startValue = range.low.toFloat()
    if (sliderState.endValue != range.high.toFloat()) sliderState.endValue = range.high.toFloat()
    var lastTick by remember { mutableStateOf(0L) }
    val last = range.stops.lastIndex
    val current by rememberUpdatedState(range)
    val change by rememberUpdatedState(onRangeChange)
    val prefix = remember(currency) { PriceDisplay.price(0.0, currency).dropLast(1) }
    fun short(i: Int) = if (kind == RangeKind.PRICE) prefix + PriceDisplay.short(range.stops[i]) else PriceDisplay.short(range.stops[i])
    fun spoken(i: Int): String {
        val v = range.stops[i]
        val text = if (kind == RangeKind.PRICE) PriceDisplay.price(v, currency) else NumberFormat.getIntegerInstance(Locale.US).format(v) + " followers"
        return if (i == 0 || i == last) "$text, no limit" else text
    }
    // Only a person's move ticks: reset and external changes never come through here.
    fun move(newLow: Int, newHigh: Int) {
        val r = current
        val next = if (newLow != r.low) r.withLow(newLow) else r.withHigh(newHigh)
        // The slider's own state follows the finger; pull it back to the stop we accepted.
        sliderState.startValue = next.low.toFloat()
        sliderState.endValue = next.high.toFloat()
        if (next == r) return
        change(next)
        val now = System.nanoTime()
        if (now - lastTick >= HAPTIC_GAP_NANOS) {
            lastTick = now
            haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }
    }
    val names = if (kind == RangeKind.PRICE) {
        stringResource(R.string.range_low_price) to stringResource(R.string.range_high_price)
    } else {
        stringResource(R.string.range_low_followers) to stringResource(R.string.range_high_followers)
    }

    // Material's own thumb semantics speak a raw number and cannot be overridden from the thumb, so the slider is
    // hidden from TalkBack and two empty boxes over the handles carry the name, value and actions instead.
    val words_range_up = stringResource(R.string.range_up)
    val words_range_down = stringResource(R.string.range_down)
    val words_range_up_big = stringResource(R.string.range_up_big)
    val words_range_down_big = stringResource(R.string.range_down_big)
    val words_range_reset = stringResource(R.string.range_reset)

    @Composable
    fun Speaker(name: String, index: Int, by: (Int) -> Unit) {
        Box(
            Modifier.size(Target).semantics {
                contentDescription = name
                stateDescription = spoken(index)
                progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..last.toFloat(), last - 1)
                setProgress { by(it.roundToInt() - index); true }
                customActions = listOf(
                    CustomAccessibilityAction(words_range_up) { by(1); true },
                    CustomAccessibilityAction(words_range_down) { by(-1); true },
                    CustomAccessibilityAction(words_range_up_big) { by(BIG_STEP); true },
                    CustomAccessibilityAction(words_range_down_big) { by(-BIG_STEP); true },
                    CustomAccessibilityAction(words_range_reset) { onReset(); true },
                )
            },
        )
    }

    Column(modifier.fillMaxWidth()) {
        if (!compact) {
            Labels(
                short(range.low), short(range.high), range.low / last.toFloat(), range.high / last.toFloat(),
                Modifier.padding(top = Spacing.s),
            )
        }
        Box(if (compact) Modifier.overflowing() else Modifier) {
            RangeSlider(
                state = sliderState,
                onValueChange = { move(it.start.roundToInt(), it.endInclusive.roundToInt()) },
                modifier = Modifier.clearAndSetSemantics { },
                startThumb = { if (compact) SmallHandle() else Handle() },
                endThumb = { if (compact) SmallHandle() else Handle() },
                track = { if (compact) ThinTrack(it) else Track(it) },
            )
            HandlePositions(range.low / last.toFloat(), range.high / last.toFloat(), Modifier.matchParentSize()) {
                Speaker(names.first, range.low) { move(current.low + it, current.high) }
                Speaker(names.second, range.high) { move(current.low, current.high + it) }
            }
        }
    }
}

@Composable
private fun Handle() {
    Box(Modifier.size(Target), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(30.dp)
                .background(StashistaTheme.colors.surface, CircleShape)
                .border(5.dp, StashistaTheme.colors.primary, CircleShape),
        )
    }
}

/**
 * Takes [CompactHeight] in the layout while the handles keep their 48 dp touch area, and reaches
 * [CompactReach] past each side, so a resting handle sits at the edge of the content.
 */
private fun Modifier.overflowing() = layout { measurable, constraints ->
    val reach = CompactReach.roundToPx()
    val placeable = measurable.measure(Constraints.fixedWidth(constraints.maxWidth + 2 * reach))
    val height = CompactHeight.roundToPx()
    layout(constraints.maxWidth, height) { placeable.place(-reach, (height - placeable.height) / 2) }
}

@Composable
private fun SmallHandle() {
    Box(Modifier.size(Target), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(18.dp)
                .background(StashistaTheme.colors.surface, CircleShape)
                .border(2.5.dp, StashistaTheme.colors.primary, CircleShape),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThinTrack(state: RangeSliderState) {
    val colors = StashistaTheme.colors
    val reach = state.trackRange.endInclusive - state.trackRange.start
    Box(
        Modifier
            .fillMaxWidth()
            .height(4.dp)
            .drawBehind {
                val from = (state.startValue - state.trackRange.start) / reach * size.width
                val to = (state.endValue - state.trackRange.start) / reach * size.width
                val round = CornerRadius(size.height / 2)
                val end = HandleRadius.toPx() // the line runs on to the outer edge of a resting handle
                drawRoundRect(colors.line, Offset(-end, 0f), Size(size.width + 2 * end, size.height), round)
                drawRoundRect(colors.action, Offset(from, 0f), Size(to - from, size.height), round)
            },
    )
}

/** Puts two [Target]-sized children where the handles are drawn. */
@Composable
private fun HandlePositions(low: Float, high: Float, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { measurables, constraints ->
        val size = Target.roundToPx()
        val track = constraints.maxWidth - size
        val placeables = measurables.map { it.measure(Constraints.fixed(size, size)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables[0].placeRelative((low * track).roundToInt(), (constraints.maxHeight - size) / 2)
            placeables[1].placeRelative((high * track).roundToInt(), (constraints.maxHeight - size) / 2)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Track(state: RangeSliderState) {
    val colors = StashistaTheme.colors
    val reach = state.trackRange.endInclusive - state.trackRange.start
    Box(
        Modifier
            .fillMaxWidth()
            .height(16.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.container)
            .drawBehind {
                val from = (state.startValue - state.trackRange.start) / reach * size.width
                val to = (state.endValue - state.trackRange.start) / reach * size.width
                drawRoundRect(colors.primary, Offset(from, 0f), Size(to - from, size.height), CornerRadius(size.height / 2))
            },
    )
}

/** Two value labels over the handles (hidden from TalkBack, the handles speak): kept inside the panel and at least [LabelGap] apart. */
@Composable
private fun Labels(low: String, high: String, lowFraction: Float, highFraction: Float, modifier: Modifier) {
    val style = MaterialTheme.typography.bodySmall.tabular()
    val color = StashistaTheme.colors.text
    Layout(
        content = {
            Text(low, style = style, color = color, maxLines = 1)
            Text(high, style = style, color = color, maxLines = 1)
        },
        modifier = modifier.fillMaxWidth().clearAndSetSemantics { },
    ) { measurables, constraints ->
        val (a, b) = measurables.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
        val w = constraints.maxWidth
        val inset = Target.roundToPx() / 2
        val track = w - 2 * inset
        val gap = LabelGap.roundToPx()
        var ax = (inset + lowFraction * track - a.width / 2f).roundToInt().coerceIn(0, w - a.width)
        var bx = (inset + highFraction * track - b.width / 2f).roundToInt().coerceIn(0, w - b.width)
        val overlap = ax + a.width + gap - bx
        if (overlap > 0) {
            ax -= overlap / 2
            bx += overlap - overlap / 2
            if (ax < 0) { bx -= ax; ax = 0 }
            if (bx + b.width > w) { ax -= bx + b.width - w; bx = w - b.width }
        }
        layout(w, maxOf(a.height, b.height)) {
            a.placeRelative(ax, 0)
            b.placeRelative(bx, 0)
        }
    }
}
