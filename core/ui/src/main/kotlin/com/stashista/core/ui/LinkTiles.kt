package com.stashista.core.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.LinkItem
import com.stashista.core.model.SiteNames

/** Titles get a third line from 1.3 times text size (DESIGN.md section 10). */
@Composable
internal fun titleLines(): Int = if (LocalDensity.current.fontScale >= 1.3f) 3 else 2

internal fun LinkItem.looksLikeVideo(): Boolean {
    val u = url.lowercase()
    return "youtu.be/" in u || "youtube.com/watch" in u || "youtube.com/shorts/" in u || "tiktok.com/" in u ||
        "/reel/" in u || "/reels/" in u || "facebook.com/watch" in u
}

internal fun LinkItem.siteName(): String = SiteNames.nameOf(domain)

/**
 * Home tile: square picture, title (2 lines), site name, play mark on video. It never shows a price.
 * Pass the tile's width in [modifier]; the grid decides it (`StashistaTheme.grid`).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LinkTile(
    link: LinkItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    showSite: Boolean = true,
) {
    val colors = StashistaTheme.colors
    val video = link.looksLikeVideo()
    val label = listOfNotNull(link.title, link.siteName().takeIf { showSite }, "video".takeIf { video }).joinToString(", ")
    Column(
        modifier
            .clip(StashistaTheme.shapes.tile)
            .background(if (selected) colors.container else colors.surface)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Open menu", role = Role.Button)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                if (selected) stateDescription = "Selected"
            }
            .padding(Spacing.s),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(StashistaTheme.shapes.tileImage)) {
            LinkImage(link.imageUrl, link.domain, Modifier.matchParentSize())
            if (selected) CheckMark(Modifier.align(Alignment.TopStart).padding(Spacing.xs))
            if (video) PlayMark(Modifier.align(Alignment.BottomEnd).padding(Spacing.xs))
        }
        Text(
            link.title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.text,
            maxLines = titleLines(),
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (showSite) {
            Text(
                link.siteName(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.text2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The same tile without the site line, for the Folders tab, open folders and profiles. */
@Composable
fun FolderLinkTile(
    link: LinkItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) = LinkTile(link, onClick, modifier, selected, onLongClick, showSite = false)

/** List row: 48 dp picture, title (2 lines), site name and folder. Rows are at least 56 dp high. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LinkRow(
    link: LinkItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = StashistaTheme.colors
    val detail = listOf(link.siteName(), link.folderPath.substringAfterLast('/'))
        .filter { it.isNotBlank() }.distinctBy { it.lowercase() }.joinToString(" · ")
    Row(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(StashistaTheme.shapes.button)
            .background(if (selected) colors.container else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Open menu", role = Role.Button)
            .semantics(mergeDescendants = true) {
                contentDescription = "${link.title}, $detail"
                if (selected) stateDescription = "Selected"
            }
            .padding(Spacing.s),
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(Spacing.touchTarget).clip(StashistaTheme.shapes.tileImage)) {
            LinkImage(link.imageUrl, link.domain, Modifier.matchParentSize())
            if (selected) CheckMark(Modifier.align(Alignment.Center))
        }
        Column(Modifier.weight(1f)) {
            Text(
                link.title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.text,
                maxLines = titleLines(),
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = colors.text2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CheckMark(modifier: Modifier) {
    val colors = StashistaTheme.colors
    Icon(
        StashistaIcons.Check,
        contentDescription = null,
        modifier = modifier.size(24.dp).clip(CircleShape).background(colors.primary).padding(3.dp),
        tint = colors.onPrimary,
    )
}

@Composable
private fun PlayMark(modifier: Modifier) {
    // Dark disc with a white mark reads on any picture.
    Icon(
        StashistaIcons.Play,
        contentDescription = null,
        modifier = modifier.size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(4.dp),
        tint = Color.White,
    )
}
