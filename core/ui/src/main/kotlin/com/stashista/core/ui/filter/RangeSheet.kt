package com.stashista.core.ui.filter

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.tabular
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.StepRange
import com.stashista.core.ui.R
import com.stashista.core.ui.RangeKind
import com.stashista.core.ui.StepRangeSlider

/**
 * The slider sheet for followers ([RangeKind.FOLLOWERS]) and shop prices ([RangeKind.PRICE]). Stateless, like
 * [com.stashista.core.ui.StepRangePanel]; keep the range with [com.stashista.core.ui.rememberStepRangeState].
 */
@Composable
fun RangeSheetContent(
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
    val price = kind == RangeKind.PRICE
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = Sizes.sheetBottom)) {
        SheetTitle(stringResource(if (price) R.string.filter_shop_prices else R.string.filter_followers))
        Column(Modifier.padding(horizontal = Spacing.xxl)) {
            Text(
                if (price) PriceDisplay.priceLabel(range, currency) else PriceDisplay.followerLabel(range),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = colors.text,
            )
            StepRangeSlider(range, kind, onRangeChange, currency = currency, onReset = onReset)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (price && currencies.size > 1 && currency != null) {
                    val spoken = stringResource(R.string.filter_currency, currency)
                    TextAction(currency, true, Modifier.semantics { contentDescription = spoken }) {
                        onCurrency(currencies[(currencies.indexOf(currency) + 1) % currencies.size])
                    }
                }
                TextAction(stringResource(R.string.filter_reset), !range.isFull, onClick = onReset)
            }
            BigButton(stringResource(R.string.filter_done), onDone, Modifier.padding(top = Spacing.s))
        }
    }
}

@Composable
private fun TextAction(label: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = StashistaTheme.colors
    Box(
        modifier.widthIn(min = Spacing.touchTarget).heightIn(min = Spacing.touchTarget).clip(StashistaTheme.shapes.button)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = Spacing.s),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (enabled) colors.primary else colors.text2)
    }
}
