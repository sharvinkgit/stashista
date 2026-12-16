package com.stashista.feature.folders

import com.stashista.core.model.CreatorRow
import com.stashista.core.model.CreatorSort
import com.stashista.core.model.StepRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CreatorSortTest {
    private val rows = listOf(
        CreatorRow(creator("zoe", followers = 900), 9),
        CreatorRow(creator("ana", name = "Ana Rao", followers = 50_000), 2),
        CreatorRow(creator("mia", followers = null), 30),
        CreatorRow(creator("bo", followers = 1_200_000), 5),
    )

    private fun handles(list: List<CreatorRow>) = list.map { it.creator.handle }

    @Test fun mostFollowersPutsUnknownLast_i07() {
        assertEquals(listOf("bo", "ana", "zoe", "mia"), handles(sortCreators(rows, CreatorSort.FOLLOWERS)))
    }

    @Test fun mostSavedBreaksTiesByFollowers_i07() {
        assertEquals(listOf("mia", "zoe", "bo", "ana"), handles(sortCreators(rows, CreatorSort.SAVED)))
    }

    @Test fun nameSortUsesTheDisplayNameThenTheHandle_i07() {
        assertEquals(listOf("ana", "bo", "mia", "zoe"), handles(sortCreators(rows, CreatorSort.NAME)))
    }

    @Test fun searchMatchesHandleOrNameWithoutCase_i07() {
        assertEquals(listOf("ana"), handles(matchCreators(rows, " RAO ")))
        assertEquals(listOf("zoe"), handles(matchCreators(rows, "ZO")))
        assertEquals(4, matchCreators(rows, "  ").size)
    }

    @Test fun noSliderWhenNobodyHasAKnownCount_i08() {
        assertNull(followerScale(listOf(CreatorRow(creator("a", followers = null), 1), CreatorRow(creator("b", followers = 0), 1))))
    }

    @Test fun sliderKeepsUnknownCountsOnlyWhileTheLowHandleIsAtZero_i08() {
        val scale = followerScale(rows)!!
        val high = scale.stops.indexOfFirst { it >= 40_000 }
        val top = StepRange(scale.stops, low = high, high = scale.stops.lastIndex)
        assertEquals(listOf("bo", "ana"), handles(filterByFollowers(sortCreators(rows, CreatorSort.FOLLOWERS), top)))
        val bottom = StepRange(scale.stops, low = 0, high = high)
        val low = handles(filterByFollowers(sortCreators(rows, CreatorSort.FOLLOWERS), bottom))
        assertEquals(listOf("zoe", "mia"), low.filter { it == "zoe" || it == "mia" || it == "bo" })
    }
}
