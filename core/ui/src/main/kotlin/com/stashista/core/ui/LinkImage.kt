package com.stashista.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.SiteNames

/**
 * The loader that fetches pictures. :app provides one built on GuardedHttp (P1-11). Without it nothing is fetched,
 * so a screen can never reach the network around the guard; the placeholder shows instead.
 */
val LocalLinkImageLoader = compositionLocalOf<ImageLoader?> { null }

/**
 * A link's picture, or a tinted block with the site's first letter while it loads, when it fails or when there is
 * none. No favicon services are used. The picture is decoration: the caller's row or card carries the spoken label.
 */
@Composable
fun LinkImage(
    imageUrl: String?,
    domain: String,
    modifier: Modifier = Modifier,
    imageLoader: ImageLoader? = LocalLinkImageLoader.current,
) {
    val colors = StashistaTheme.colors
    Box(modifier.background(colors.surfaceHigh), contentAlignment = Alignment.Center) {
        Text(
            firstLetter(domain),
            style = MaterialTheme.typography.titleMedium,
            color = colors.text2,
        )
        if (imageUrl != null && imageLoader != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(imageUrl).build(),
                contentDescription = null,
                imageLoader = imageLoader,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

internal fun firstLetter(domain: String): String =
    SiteNames.nameOf(domain).firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
