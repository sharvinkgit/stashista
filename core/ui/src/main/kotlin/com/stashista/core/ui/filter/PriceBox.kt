package com.stashista.core.ui.filter

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.tabular
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.StepRange
import com.stashista.core.ui.FILTER_DELAY_MILLIS
import com.stashista.core.ui.R
import com.stashista.core.ui.RangeKind
import com.stashista.core.ui.StepRangeSlider
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val MIN_STOPS = 3
private const val MIDDLE = 1_000.0

/** The handles for a filter's [min] and [max]. A value that is no longer a stop rests that handle at its end. */
private fun handles(stops: List<Double>, min: Double?, max: Double?): StepRange {
    val low = min?.let(stops::indexOf)?.takeIf { it in 1 until stops.lastIndex } ?: 0
    val high = max?.let(stops::indexOf)?.takeIf { it > low && it < stops.lastIndex } ?: stops.lastIndex
    return StepRange(stops, low, high)
}

private fun StepRange.min() = stops[low].takeIf { low > 0 }
private fun StepRange.max() = stops[high].takeIf { high < stops.lastIndex }

/**
 * The price box above Shopping: two handles from the cheapest to the dearest product. [min] and [max] are the filter's
 * values (null = that end); [onChange] runs shortly after the handles stop. With fewer than 3 stops it draws nothing.
 * Keep it composed even then: it also lets go of values that the stops no longer have.
 */
@Composable
fun PriceBox(
    stops: List<Double>,
    min: Double?,
    max: Double?,
    onChange: (min: Double?, max: Double?) -> Unit,
    modifier: Modifier = Modifier,
    currency: String? = null,
    currencies: List<String> = emptyList(),
    onCurrency: (String) -> Unit = {},
) {
    if (stops.isEmpty()) return // still loading, or no prices: leave the filter alone
    val latest by rememberUpdatedState(onChange)
    if (stops.size < MIN_STOPS) {
        LaunchedEffect(min, max) { if (min != null || max != null) latest(null, null) }
        return
    }
    var range by remember(stops, min, max) { mutableStateOf(handles(stops, min, max)) }
    LaunchedEffect(range, min, max) {
        if (range.min() != min || range.max() != max) {
            delay(FILTER_DELAY_MILLIS)
            latest(range.min(), range.max())
        }
    }

    val colors = StashistaTheme.colors
    val from = PriceDisplay.price(stops[range.low], currency)
    val to = PriceDisplay.price(stops[range.high], currency)
    val title = MaterialTheme.typography.labelMedium
    Column(
        modifier
            .fillMaxWidth()
            .background(colors.surface, StashistaTheme.shapes.card)
            .border(1.dp, colors.line, StashistaTheme.shapes.card)
            .padding(start = 13.dp, end = 13.dp, top = 3.dp, bottom = 4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.filter_price), Modifier.padding(end = Spacing.s), style = title, color = colors.text)
            if (currencies.size > 1 && currency != null) CurrencyButton(currency, currencies, onCurrency)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Text(
                    stringResource(R.string.filter_price_range, from, to),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = title.tabular(),
                    color = colors.primary,
                )
            }
        }
        StepRangeSlider(
            range, RangeKind.PRICE, { range = it },
            currency = currency, onReset = { range = range.reset() }, compact = true,
        )
        val middle = stops.indexOf(MIDDLE)
        EndLabels(
            PriceDisplay.price(stops.first(), currency),
            PriceDisplay.price(stops.last(), currency),
            if (middle < 0) null else PriceDisplay.price(MIDDLE, currency),
            middle / stops.lastIndex.toFloat(),
        )
    }
}

/** A small drawn mark with a 48 dp touch area that does not make the box higher. */
@Composable
private fun CurrencyButton(currency: String, currencies: List<String>, onCurrency: (String) -> Unit) {
    val spoken = stringResource(R.string.filter_currency, currency)
    Box(
        Modifier
            .clickable(role = Role.Button) { onCurrency(currencies[(currencies.indexOf(currency) + 1) % currencies.size]) }
            .semantics { contentDescription = spoken }
            .sizeIn(minWidth = Spacing.touchTarget),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            currency,
            style = MaterialTheme.typography.labelMedium,
            color = StashistaTheme.colors.primary,
        )
    }
}

/** The cheapest and dearest price under the line, and [middle] at [at] only where it fits between them. */
@Composable
private fun EndLabels(first: String, last: String, middle: String?, at: Float) {
    val style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal).tabular()
    val color = StashistaTheme.colors.text2
    Layout(
        content = {
            Text(first, style = style, color = color, maxLines = 1)
            Text(last, style = style, color = color, maxLines = 1)
            if (middle != null) Text(middle, style = style, color = color, maxLines = 1)
        },
        modifier = Modifier.fillMaxWidth(),
    ) { measurables, constraints ->
        val texts = measurables.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
        val width = constraints.maxWidth
        layout(width, texts.maxOf { it.height }) {
            texts[0].placeRelative(0, 0)
            texts[1].placeRelative(width - texts[1].width, 0)
            val mid = texts.getOrNull(2) ?: return@layout
            val handle = 9.dp.roundToPx()
            val gap = Spacing.s.roundToPx()
            val x = (handle + (width - 2 * handle) * at - mid.width / 2f).roundToInt()
            if (x >= texts[0].width + gap && x + mid.width + gap <= width - texts[1].width) mid.placeRelative(x, 0)
        }
    }
}
