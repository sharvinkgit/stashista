package com.stashista.feature.cart

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.tabular
import com.stashista.core.model.LinkItem
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.SiteNames
import com.stashista.core.ui.LinkImage
import com.stashista.core.ui.shell.RowBox

/** Picture, title, site and [content]; tap opens (or selects), long press opens the menu. [trailing] sits at the end. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LinkRowShell(
    link: LinkItem,
    imageSize: androidx.compose.ui.unit.Dp,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    trailing: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = StashistaTheme.colors
    val selectedText = stringResource(R.string.cart_selected)
    val openMenu = stringResource(R.string.cart_open_menu)
    RowBox(
        Modifier
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = openMenu, role = Role.Button)
            .semantics { if (selected) stateDescription = selectedText },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (selected) Modifier.background(colors.container) else Modifier)
                .padding(Spacing.m),
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            verticalAlignment = Alignment.Top,
        ) {
            LinkImage(link.imageUrl, link.domain, Modifier.size(imageSize).clip(StashistaTheme.shapes.tileImage))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(link.title, style = MaterialTheme.typography.titleSmall, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(SiteNames.nameOf(link.domain), style = MaterialTheme.typography.bodySmall, color = colors.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                content()
            }
            Box(Modifier.defaultMinSize(minWidth = Spacing.s)) { trailing() }
        }
    }
}

/** Price strip: sale price, struck-through original, "Sold out" or "Price n/a" (PARITY H01). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PriceLine(link: LinkItem) {
    val colors = StashistaTheme.colors
    val shown = PriceDisplay.shown(link.price, link.originalPrice)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.Center) {
        if (shown == null) {
            if (!link.soldOut) Text(stringResource(R.string.cart_price_na), style = MaterialTheme.typography.bodySmall, color = colors.text2)
        } else {
            Text((if (link.priceApprox) "~" else "") + shown.sale, style = MaterialTheme.typography.titleSmall.tabular(), color = colors.text)
            shown.original?.let {
                Text(it, style = MaterialTheme.typography.bodySmall.tabular(), color = colors.text2, textDecoration = TextDecoration.LineThrough)
            }
        }
        if (link.soldOut) Text(stringResource(R.string.cart_sold_out), style = MaterialTheme.typography.labelLarge, color = colors.error)
    }
}
