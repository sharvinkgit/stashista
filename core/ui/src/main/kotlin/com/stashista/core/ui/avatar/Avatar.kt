package com.stashista.core.ui.avatar

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.stashista.core.designsystem.StashistaTheme
import java.io.File

/**
 * The folder profile photos live in (the sanitised files of `PhotoSanitizer`). :app provides it; without it no photo
 * is read and the drawn avatar or the letter shows. A photo name from the database is never trusted as a path.
 */
val LocalPhotosDir = compositionLocalOf<File?> { null }

/** The file [name] inside [dir], or null if [name] is not a plain file name directly in [dir]. */
internal fun photoFileIn(dir: File, name: String): File? {
    if (name.isEmpty() || name.any { it == '/' || it == '\\' || it == '\u0000' } || name == "." || name == "..") return null
    val file = File(dir, name)
    return file.takeIf { it.canonicalFile.parentFile == dir.canonicalFile }
}

/**
 * A person's picture: the saved photo, else the drawn [recipe], else the first letter of [name]. The content
 * description is [name]. Round, so any [size] works; the caller adds the touch target if it is tappable.
 */
@Composable
fun UserAvatar(photoFile: String?, recipe: AvatarRecipe?, name: String, size: Dp, modifier: Modifier = Modifier) {
    val colors = StashistaTheme.colors
    val dir = LocalPhotosDir.current
    val photo = remember(dir, photoFile) { if (dir != null && photoFile != null) photoFileIn(dir, photoFile) else null }
    Box(
        modifier.size(size).clip(CircleShape).background(colors.container).semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        if (recipe != null) {
            Image(rememberVectorPainter(remember(recipe) { AvatarParts.vector(recipe) }), null, Modifier.size(size))
        } else {
            Text(
                name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
                Modifier.clearAndSetSemantics {},
                // In dp, so large text cannot push the letter out of its circle.
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = with(LocalDensity.current) { initialSize(size.value).dp.toSp() },
                    lineHeight = TextUnit.Unspecified,
                ),
                color = colors.onContainer,
            )
        }
        if (photo != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(photo).build(),
                contentDescription = null,
                modifier = Modifier.size(size),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

private fun initialSize(dp: Float): Float = (dp * 0.42f).coerceAtLeast(12f)
