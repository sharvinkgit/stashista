package com.stashista.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.ImageLoader
import coil3.compose.AsyncImage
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
 * [ContentScale.Fit] shows the whole picture on the tinted block.
 */
@Composable
fun LinkImage(
    imageUrl: String?,
    domain: String,
    modifier: Modifier = Modifier,
    imageLoader: ImageLoader? = LocalLinkImageLoader.current,
    contentScale: ContentScale = ContentScale.Crop,
) {
    var loaded by remember(imageUrl) { mutableStateOf(false) }
    Box(modifier.background(StashistaTheme.colors.surfaceHigh), contentAlignment = Alignment.Center) {
        // A picture shown whole may not cover the letter, so the letter goes once the picture is there.
        if (!loaded) {
            Text(firstLetter(domain), style = MaterialTheme.typography.titleMedium, color = StashistaTheme.colors.text2)
        }
        if (imageUrl != null && imageLoader != null) {
            AsyncImage(
                model = imageUrl, // the address itself, so a recomposition never builds a new request
                contentDescription = null,
                imageLoader = imageLoader,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
                onSuccess = { loaded = true },
            )
        }
    }
}

internal fun firstLetter(domain: String): String =
    SiteNames.nameOf(domain).firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
