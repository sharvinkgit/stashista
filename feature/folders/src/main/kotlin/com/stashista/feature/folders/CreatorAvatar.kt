package com.stashista.feature.folders

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Creator
import com.stashista.core.ui.LinkImage

/**
 * Round photo with a ring, or the first letter while there is no photo or it fails (I06). Decoration only: the row or
 * page that holds it carries the spoken text. [creator] null = not loaded yet.
 */
@Composable
internal fun CreatorAvatar(creator: Creator?, size: Dp, modifier: Modifier = Modifier) {
    val ring = StashistaTheme.colors.primary
    Box(modifier.size(size).border(2.dp, ring, CircleShape).padding(4.dp).clip(CircleShape)) {
        LinkImage(creator?.avatarUrl?.takeIf { it.isNotBlank() }, creator?.shownName().orEmpty().ifBlank { "?" }, Modifier.fillMaxSize())
    }
}
