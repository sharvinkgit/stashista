package com.stashista.core.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.StashistaType
import com.stashista.core.designsystem.ThevaFixed
import com.stashista.core.designsystem.tabular
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.SiteNames
import com.stashista.core.ui.LinkImage
import com.stashista.core.ui.R
import java.util.Locale

/**
 * A video or a product in the grid. The picture is shown whole. A product has its price on the picture, a video its
 * length. Press and hold is the same as the three dots. [tags] are tag names, in the order to show.
 */
@Composable
fun MediaCard(
    link: LinkItem,
    tags: List<String>,
    onOpen: () -> Unit,
    onOptions: () -> Unit,
    onFavourite: () -> Unit,
    onTag: (String) -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val colors = StashistaTheme.colors
    val product = link.category == LinkCategory.PRODUCT
    val source = link.socialApp?.takeIf { it.isNotBlank() } ?: SiteNames.nameOf(link.domain)
    CardBox(
        spoken = spokenMedia(link, source, tags),
        actions = cardActions(link.favourite, tags, onOpen, onOptions, onFavourite, onTag),
        onOpen = onOpen,
        onOptions = onOptions,
        selected = selected,
        modifier = modifier,
    ) {
        Box(propagateMinConstraints = true) {
            // Space between: in a row of cards the source line sits at the bottom of the tallest one.
            Column(verticalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Box(Modifier.fillMaxWidth().height(Sizes.cardPicture)) {
                        LinkImage(link.imageUrl, link.domain, Modifier.matchParentSize(), contentScale = ContentScale.Fit)
                        PictureBadge(link, product, Modifier.align(Alignment.BottomStart).padding(Sizes.badgeInset))
                        if (selected) {
                            Icon(
                                StashistaIcons.Check,
                                null,
                                Modifier.align(Alignment.TopStart).padding(Sizes.dotsInset).size(Sizes.dotsCircle)
                                    .clip(CircleShape).background(colors.primary).padding(3.dp),
                                tint = colors.onPrimary,
                            )
                        }
                    }
                    Column(Modifier.padding(start = 8.dp, top = 5.dp, end = 7.dp)) {
                        Text(
                            link.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.text,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TagRow(tags, onTag, Modifier.padding(top = 4.dp))
                    }
                }
                Row(
                    // The end is kept free for the heart.
                    Modifier.padding(start = 8.dp, top = 6.dp, end = 23.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val icon = if (product && link.inCart) StashistaIcons.Cart else sourceIcon(source, product)
                    Icon(icon, null, Modifier.size(12.dp), tint = colors.primary)
                    Text(
                        source,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSoft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(Modifier.matchParentSize()) {
                Dots(onOptions, Modifier.align(Alignment.TopEnd))
                Heart(link.favourite, onFavourite, end = 6, bottom = 8, Modifier.align(Alignment.BottomEnd))
            }
        }
    }
}

@Composable
private fun Dots(onClick: () -> Unit, modifier: Modifier) {
    Box(modifier.size(Sizes.dotsTouch).clickable(onClick = onClick), contentAlignment = Alignment.TopEnd) {
        Icon(
            StashistaIcons.More,
            null,
            Modifier.padding(Sizes.dotsInset).size(Sizes.dotsCircle).shadow(1.dp, CircleShape)
                .background(ThevaFixed.dots).padding(3.dp),
            tint = ThevaFixed.onDots,
        )
    }
}

/** Length of a video, or price of a product; nothing when neither is known. */
@Composable
private fun PictureBadge(link: LinkItem, product: Boolean, modifier: Modifier) {
    // The old price only fits on the wider card of 2 per row.
    val wide = StashistaTheme.grid.tiles(0.dp) is GridCells.Fixed
    val soldOut = stringResource(R.string.card_sold_out)
    val text = if (product) priceBadge(link, soldOut, wide) else link.durationSec?.let { durationText(it) }
    if (text == null) return
    val old = if (product && wide && !link.soldOut) PriceDisplay.shown(link.price, link.originalPrice)?.original else null
    Text(
        buildAnnotatedString {
            append(text)
            if (old != null) {
                append(" ")
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(old) }
            }
        },
        modifier.clip(RoundedCornerShape(Sizes.badgeCorner)).background(ThevaFixed.badge).padding(horizontal = 5.dp),
        style = StashistaType.tag.tabular(),
        color = ThevaFixed.onBadge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** "₹385 −23%", "~₹385" (price not confirmed on the page) or "Sold out". The discount is left out at [wide]. */
internal fun priceBadge(link: LinkItem, soldOut: String, wide: Boolean = false): String? {
    if (link.soldOut) return soldOut
    val shown = PriceDisplay.shown(link.price, link.originalPrice) ?: return null
    val off = if (wide) "" else shown.percentOff?.let { " −$it%" }.orEmpty()
    return (if (link.priceApprox) "~" else "") + shown.sale + off
}

/** "1:08", "20:57", "1:02:03". */
internal fun durationText(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    return if (s < 3600) String.format(Locale.US, "%d:%02d", s / 60, s % 60)
    else String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
}

@Composable
private fun spokenDuration(seconds: Int): String = listOf(
    R.plurals.card_hours to seconds / 3600,
    R.plurals.card_minutes to seconds / 60 % 60,
    R.plurals.card_seconds to seconds % 60,
).filter { it.second > 0 }.map { (id, n) -> pluralStringResource(id, n, n) }.joinToString(" ")

@Composable
private fun spokenMedia(link: LinkItem, source: String, tags: List<String>): String {
    val parts = mutableListOf(link.title, source)
    if (link.category == LinkCategory.PRODUCT) {
        val shown = PriceDisplay.shown(link.price, link.originalPrice)
        when {
            shown == null -> parts += stringResource(R.string.card_price_missing)
            link.priceApprox -> parts += stringResource(R.string.card_price_about, shown.sale)
            else -> parts += shown.sale
        }
        shown?.original?.let { parts += stringResource(R.string.card_price_was, it) }
        shown?.percentOff?.let { parts += stringResource(R.string.card_price_off, it) }
        if (link.soldOut) parts += stringResource(R.string.card_sold_out)
        if (link.inCart) parts += stringResource(R.string.card_in_cart)
    } else {
        link.durationSec?.takeIf { it > 0 }?.let { parts += spokenDuration(it) }
    }
    spokenTags(tags)?.let { parts += it }
    if (link.favourite) parts += stringResource(R.string.card_favourite_state)
    return parts.joinToString(", ")
}

/** The design's line icons for the apps it draws, a shop mark for products, a globe for the rest. */
fun sourceIcon(source: String, shop: Boolean): ImageVector = when {
    shop -> StashistaIcons.Store
    else -> when (source.lowercase(Locale.ROOT)) {
        "youtube" -> StashistaIcons.YouTube
        "instagram" -> StashistaIcons.Instagram
        "pinterest" -> StashistaIcons.Pinterest
        "facebook" -> StashistaIcons.Facebook
        "tiktok" -> StashistaIcons.TikTok
        else -> StashistaIcons.Websites
    }
}
