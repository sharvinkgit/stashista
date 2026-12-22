package com.stashista.core.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.ui.LinkImage
import com.stashista.core.ui.R
import com.stashista.core.ui.firstLetter

/** The second line of a row: the address, number or email, or the site's real host for a web page. */
fun otherDetail(link: LinkItem): String = link.detail.ifBlank { link.domain.removePrefix("www.") }

/**
 * A map place, phone number, web page, email or file. The pill on the right only names what a tap does; the whole row
 * is the target. [detail] is the second line, so a screen can add to it.
 */
@Composable
fun OtherRow(
    link: LinkItem,
    tags: List<String>,
    onOpen: () -> Unit,
    onOptions: () -> Unit,
    onFavourite: () -> Unit,
    onTag: (String) -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    detail: String = otherDetail(link),
) {
    val colors = StashistaTheme.colors
    val verb = stringResource(
        when (link.kind) {
            LinkKind.MAP -> R.string.card_open_map
            LinkKind.PHONE -> R.string.card_call
            LinkKind.EMAIL -> R.string.card_email
            else -> R.string.card_open
        },
    )
    val spoken = listOfNotNull(
        link.title,
        detail.takeIf { it.isNotBlank() },
        spokenTags(tags),
        stringResource(R.string.card_favourite_state).takeIf { link.favourite },
    ).joinToString(", ")
    CardBox(
        spoken = spoken,
        actions = cardActions(link.favourite, tags, onOpen, onOptions, onFavourite, onTag),
        onOpen = onOpen,
        onOptions = onOptions,
        selected = selected,
        modifier = modifier,
    ) {
        Box(propagateMinConstraints = true) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = Sizes.otherRow).padding(start = 10.dp, top = 9.dp, end = 44.dp, bottom = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OtherTile(link, selected)
                Column(Modifier.weight(1f)) {
                    Text(
                        link.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.text,
                    )
                    if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.text2)
                    TagRow(tags, onTag, Modifier.padding(top = 4.dp))
                }
                Text(
                    verb,
                    Modifier.border(Sizes.chipLine, colors.outline, StashistaTheme.shapes.button)
                        .padding(horizontal = 11.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.text,
                )
            }
            Box(Modifier.matchParentSize()) {
                Box(
                    Modifier.align(Alignment.TopEnd).size(Sizes.dotsTouch).clickable(onClick = onOptions),
                    contentAlignment = Alignment.TopEnd,
                ) {
                    Icon(StashistaIcons.More, null, Modifier.padding(7.dp).size(18.dp), tint = colors.text)
                }
                Heart(link.favourite, onFavourite, end = 9, bottom = 9, Modifier.align(Alignment.BottomEnd))
            }
        }
    }
}

/** A saved picture shows itself; a web page its first letter; the rest the mark of what they are. */
@Composable
private fun OtherTile(link: LinkItem, selected: Boolean) {
    val colors = StashistaTheme.colors
    val shape = RoundedCornerShape(Sizes.otherTileCorner)
    val box = Modifier.size(Sizes.otherTile).clip(shape).background(colors.container)
    val icon = if (selected) StashistaIcons.Check else when (link.kind) {
        LinkKind.MAP -> StashistaIcons.Place
        LinkKind.PHONE -> StashistaIcons.Phone
        LinkKind.EMAIL -> StashistaIcons.Mail
        LinkKind.FILE -> StashistaIcons.File
        LinkKind.LINK -> null
    }
    when {
        !selected && link.isImage && link.imageUrl != null -> LinkImage(link.imageUrl, link.domain, box)
        else -> Box(box, contentAlignment = Alignment.Center) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(22.dp), tint = colors.primary)
            } else {
                // In dp, so large text cannot cut the letter off in its tile.
                Text(
                    firstLetter(link.domain),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = with(LocalDensity.current) { 20.dp.toSp() },
                        lineHeight = TextUnit.Unspecified,
                    ),
                    color = colors.primary,
                )
            }
        }
    }
}
