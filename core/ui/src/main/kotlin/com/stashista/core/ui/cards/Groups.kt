package com.stashista.core.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.ui.LocalLinkImageLoader

/**
 * Up to 4 pictures side by side, each at its own shape and never cropped. Each takes room by its width, and no more
 * are added once the strip (2.3 : 1) is about full, so wide pictures do not shrink to slivers.
 */
@Composable
fun CoverStrip(pictures: List<String>, modifier: Modifier = Modifier) {
    val loader = LocalLinkImageLoader.current
    val shapes = remember(pictures) { mutableStateMapOf<Int, Float>() } // width / height, once loaded
    Row(
        modifier.fillMaxWidth().aspectRatio(Sizes.GROUP_STRIP_RATIO).background(StashistaTheme.colors.surfaceHigh),
        horizontalArrangement = Arrangement.spacedBy(Sizes.groupStripGap),
    ) {
        if (loader == null) return@Row
        var filled = 0f
        for (i in 0 until minOf(pictures.size, 4)) {
            if (filled >= 2f) break
            val shape = shapes[i] ?: 1f
            filled += shape
            AsyncImage(
                model = pictures[i],
                contentDescription = null,
                imageLoader = loader,
                modifier = Modifier.weight(shape).fillMaxHeight(),
                contentScale = ContentScale.Fit,
                onSuccess = {
                    val image = it.result.image
                    if (image.width > 0 && image.height > 0) {
                        shapes[i] = (image.width.toFloat() / image.height).coerceIn(0.3f, 3f)
                    }
                },
            )
        }
    }
}

/** An app, shop or tag with its pictures and count, 2 per row. */
@Composable
fun GroupTile(
    name: String,
    count: String,
    pictures: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val colors = StashistaTheme.colors
    val shape = StashistaTheme.shapes.tile
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    Column(
        modifier
            .clip(shape)
            .background(if (pressed) colors.container else colors.surface)
            .border(Sizes.cardLine, colors.line, shape)
            .clickable(press, ripple(), role = Role.Button, onClick = onClick),
    ) {
        CoverStrip(pictures)
        Column(Modifier.padding(start = 11.dp, top = 7.dp, end = 11.dp, bottom = 9.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) Icon(icon, null, Modifier.size(Sizes.filterChipIcon), tint = colors.primary)
                Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
            }
            Text(count, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Normal, color = colors.text2)
        }
    }
}

/**
 * A creator or brand in a boxed list. [first] and [last] round the box's corners, so a lazy list draws one box out of
 * many rows. Without a picture [icon] is shown.
 */
@Composable
fun GroupRow(
    name: String,
    detail: String,
    pictureUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = StashistaIcons.Person,
    first: Boolean = true,
    last: Boolean = true,
) {
    val colors = StashistaTheme.colors
    val loader = LocalLinkImageLoader.current
    val top = if (first) 16.dp else 0.dp
    val bottom = if (last) 16.dp else 0.dp
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(top, top, bottom, bottom))
            .background(colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .drawBehind {
                // The box's edge: a side that another row continues is drawn outside this row, where it is clipped.
                val line = 1.dp.toPx()
                val corner = 16.dp.toPx()
                val from = if (first) line / 2 else -corner
                val to = if (last) size.height - line / 2 else size.height + corner
                drawRoundRect(
                    colors.line, Offset(line / 2, from), Size(size.width - line, to - from),
                    CornerRadius(corner), style = Stroke(line),
                )
                if (!first) {
                    drawLine(colors.line, Offset(Sizes.groupRowLineStart.toPx(), 0f), Offset(size.width, 0f), 1.dp.toPx())
                }
            }
            .heightIn(min = Sizes.groupRow)
            .padding(start = 8.dp, top = 7.dp, end = 12.dp, bottom = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(Sizes.rowGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(Sizes.groupRowPictureWidth, Sizes.groupRowPictureHeight)
                .clip(StashistaTheme.shapes.tileImage).background(colors.surfaceHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (pictureUrl == null || loader == null) {
                Icon(icon, null, Modifier.size(Sizes.rowIcon), tint = colors.primary)
            } else {
                AsyncImage(pictureUrl, null, loader, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.text)
            Text(detail, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Normal, color = colors.text2)
        }
        Icon(StashistaIcons.ChevronRight, null, Modifier.size(18.dp), tint = colors.text2)
    }
}

/** A round topic on a creator's page; tapping filters. Round pictures are the one place they are cropped. */
@Composable
fun TopicCircle(
    name: String,
    pictureUrl: String?,
    chosen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StashistaTheme.colors
    val loader = LocalLinkImageLoader.current
    val fontScale = LocalDensity.current.fontScale
    Column(
        modifier
            .width(64.dp * fontScale.coerceAtLeast(1f))
            .toggleable(value = chosen, role = Role.Checkbox, onValueChange = { onClick() }),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            Modifier.size(64.dp)
                .border(if (chosen) 3.dp else 1.5.dp, if (chosen) colors.action else colors.outline, CircleShape)
                .padding(if (chosen) 3.dp else 2.dp)
                .clip(CircleShape)
                .background(colors.surfaceHigh),
        ) {
            if (pictureUrl != null && loader != null) {
                AsyncImage(pictureUrl, null, loader, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        Text(
            name,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
            color = if (chosen) colors.text else colors.textSoft,
            textAlign = TextAlign.Center,
        )
    }
}
