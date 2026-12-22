package com.stashista.feature.videos.all

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.stashista.feature.videos.R

/** The fixed English labels of `ShelfQuery`, translated. Names of apps, creators and tags pass through. */
@Composable
internal fun coreLabel(value: String): String {
    val id = when (value) {
        "Creator not known" -> R.string.videos_creator_unknown
        "Under 1 minute" -> R.string.videos_under_1
        "1 to 5 minutes" -> R.string.videos_1_to_5
        "5 to 20 minutes" -> R.string.videos_5_to_20
        "Over 20 minutes" -> R.string.videos_over_20
        "Length not known" -> R.string.videos_length_unknown
        else -> return value
    }
    return stringResource(id)
}
