package com.stashista.feature.videos.creator

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.stashista.core.designsystem.Spacing
import com.stashista.core.model.PriceDisplay
import com.stashista.core.ui.cards.GroupRow
import com.stashista.feature.videos.R

/** The boxed list: picture, name, "8 videos on Pinterest · 1.2M followers". */
internal fun LazyListScope.creatorRows(people: List<Person>, onOpen: (String) -> Unit) {
    itemsIndexed(people, key = { _, p -> "creator:" + (p.key ?: UNKNOWN_CREATOR) }) { index, person ->
        Box(Modifier.padding(horizontal = Spacing.screenEdge)) {
            GroupRow(
                person.shownName(),
                person.detail(),
                person.picture ?: person.videos.firstNotNullOfOrNull { it.imageUrl },
                { onOpen(person.id) },
                first = index == 0,
                last = index == people.lastIndex,
            )
        }
    }
}

@Composable
internal fun Person.shownName(): String = if (key == null) stringResource(R.string.videos_creator_unknown) else name

@Composable
private fun Person.detail(): String {
    val count = videos.size
    if (key == null) return pluralStringResource(R.plurals.videos_count, count, count)
    val text = pluralStringResource(R.plurals.videos_count_on, count, count, apps.joinToString(", "))
    val followers = followers ?: return text
    return stringResource(R.string.videos_with_followers, text, PriceDisplay.short(followers.toDouble()))
}
