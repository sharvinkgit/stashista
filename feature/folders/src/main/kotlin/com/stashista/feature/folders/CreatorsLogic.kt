package com.stashista.feature.folders

import com.stashista.core.model.Creator
import com.stashista.core.model.CreatorRow
import com.stashista.core.model.CreatorSort
import com.stashista.core.model.Measure
import com.stashista.core.model.StepRange

/** Pure rules of the creator list (PARITY I06 to I08). */

/** The name to show and sort by: the display name, else the handle. */
internal fun Creator.shownName(): String = displayName?.takeIf { it.isNotBlank() } ?: handle

/** The name line under the handle; nothing when it only repeats the handle. */
internal fun Creator.extraName(): String? = displayName?.takeIf { it.isNotBlank() && !it.equals(handle, ignoreCase = true) }

/** I07: search by handle or name, without regard to upper or lower case. */
internal fun matchCreators(rows: List<CreatorRow>, query: String): List<CreatorRow> {
    val text = query.trim()
    if (text.isEmpty()) return rows
    return rows.filter { it.creator.handle.contains(text, true) || it.creator.displayName.orEmpty().contains(text, true) }
}

private val ByName = compareBy<CreatorRow, String>(String.CASE_INSENSITIVE_ORDER) { it.creator.shownName() }

/** I07: most followers, most saved, or A to Z. A creator with unknown followers always comes after known ones. */
internal fun sortCreators(rows: List<CreatorRow>, sort: CreatorSort): List<CreatorRow> {
    val unknownLast = compareBy<CreatorRow> { it.creator.followers == null }
    val order: Comparator<CreatorRow> = when (sort) {
        CreatorSort.FOLLOWERS -> unknownLast.thenByDescending { it.creator.followers ?: 0L }.thenByDescending { it.saved }.then(ByName)
        CreatorSort.SAVED -> compareByDescending<CreatorRow> { it.saved }.then(unknownLast).thenByDescending { it.creator.followers ?: 0L }.then(ByName)
        CreatorSort.NAME -> ByName
    }
    return rows.sortedWith(order)
}

/** I08: the stops of the follower slider, or null while no creator has a known count above zero (no slider then). */
internal fun followerScale(rows: List<CreatorRow>): StepRange? =
    StepRange.of(rows.maxOfOrNull { it.creator.followers ?: 0L }?.toDouble() ?: 0.0)

/** I08: keeps the creators the slider lets through; unknown counts stay while the low handle is at zero. */
internal fun filterByFollowers(rows: List<CreatorRow>, range: StepRange?): List<CreatorRow> =
    StepRange.filter(rows, range, null) { r -> r.creator.followers?.toDouble()?.let { Measure(it) } }.items
