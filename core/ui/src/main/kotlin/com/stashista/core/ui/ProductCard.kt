package com.stashista.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.tabular
import com.stashista.core.model.LinkItem
import com.stashista.core.model.PriceDisplay

/**
 * Product card: picture with discount badge, title, price strip, stock and folder, site name and a 48 dp cart
 * button. "~" before the price means the AI could not confirm it on the page; it is spoken as "about".
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProductCard(
    link: LinkItem,
    onClick: () -> Unit,
    onCartClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    /** False for sources that cannot add to a cart (received profiles): the button is not drawn. */
    showCart: Boolean = true,
) {
    val colors = StashistaTheme.colors
    val shown = PriceDisplay.shown(link.price, link.originalPrice)
    val about = if (link.priceApprox) "about " else ""
    val spoken = buildList {
        add(link.title)
        add(if (shown == null) "price not found" else about + shown.sale)
        shown?.original?.let { add("was $it") }
        shown?.percentOff?.let { add("$it percent off") }
        if (link.soldOut) add("sold out")
        add(link.siteName())
    }.joinToString(", ")
    Column(
        modifier
            .clip(StashistaTheme.shapes.card)
            .background(if (selected) colors.container else colors.surface)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Open menu", role = Role.Button)
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(Spacing.s),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(StashistaTheme.shapes.productImage)) {
            LinkImage(link.imageUrl, link.domain, Modifier.matchParentSize().alpha(if (link.soldOut) 0.62f else 1f))
            shown?.percentOff?.let {
                Text(
                    "$it% off",
                    Modifier.align(Alignment.TopStart).padding(Spacing.xs)
                        .clip(RoundedCornerShape(8.dp)).background(colors.primary).padding(Spacing.s, 2.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onPrimary,
                )
            }
        }
        Text(
            link.title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.text,
            maxLines = titleLines(),
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        FlowRow(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.surfaceHigh).padding(Spacing.s, Spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalArrangement = Arrangement.Center,
        ) {
            if (shown == null) {
                Text("Price not found", style = MaterialTheme.typography.bodySmall, color = colors.text2)
            } else {
                Text(
                    (if (link.priceApprox) "~" else "") + shown.sale,
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    color = colors.text,
                )
                shown.original?.let {
                    Text(
                        it,
                        Modifier.align(Alignment.CenterVertically),
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = colors.text2,
                        textDecoration = TextDecoration.LineThrough,
                    )
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (link.soldOut) {
                Text("Sold out", style = MaterialTheme.typography.labelLarge, color = colors.error)
            } else if (shown != null) {
                Text("In stock", style = MaterialTheme.typography.bodySmall, color = colors.ok)
            }
            link.folderPath.substringAfterLast('/').takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = colors.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(link.siteName(), style = MaterialTheme.typography.bodySmall, color = colors.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (showCart) CartButton(link, onCartClick, Modifier.fillMaxWidth())
    }
}

@Composable
private fun CartButton(link: LinkItem, onClick: () -> Unit, modifier: Modifier) {
    val size = Modifier.defaultMinSize(minHeight = Spacing.touchTarget)
    val shape = StashistaTheme.shapes.button
    val compact = PaddingValues(horizontal = Spacing.s)
    when {
        link.isOrder -> Button(onClick, modifier.then(size), enabled = false, shape = shape, contentPadding = compact) { Text("Ordered") }
        link.inCart -> FilledTonalButton(onClick, modifier.then(size), shape = shape, contentPadding = compact) {
            Icon(StashistaIcons.Check, null, Modifier.size(18.dp))
            Text("In cart", Modifier.padding(start = Spacing.xs))
        }
        else -> Button(onClick, modifier.then(size), shape = shape, contentPadding = compact) {
            Icon(StashistaIcons.Cart, null, Modifier.size(18.dp))
            Text("Add to cart", Modifier.padding(start = Spacing.xs))
        }
    }
}
