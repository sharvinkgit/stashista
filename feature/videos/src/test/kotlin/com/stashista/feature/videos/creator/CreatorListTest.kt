package com.stashista.feature.videos.creator

import com.stashista.core.model.Creator
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.feature.videos.all.matching
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CreatorListTest {
    private fun creator(handle: String, followers: Long?, platform: String = "YouTube", person: Long? = null) = Creator(
        id = "${platform.lowercase()}:$handle", platform = platform, handle = handle, profileUrl = "https://example.com/$handle",
        followers = followers, personId = person,
    )

    private var lastId = 0L
    private fun video(creator: Creator?, app: String = creator?.platform ?: "YouTube", category: LinkCategory = LinkCategory.SOCIAL): LinkItem {
        val id = ++lastId
        return LinkItem(
            id = id, url = "https://example.com/v/$id", canonicalKey = "k$id", title = "Video $id", domain = "example.com",
            category = category, folderPath = "Social/$app", socialApp = app, creatorId = creator?.id, createdAt = id, updatedAt = id,
        )
    }

    private val big = creator("big", 5_000_000)
    private val busy = creator("busy", 100)
    private val quiet = creator("Anu", null)
    private val creators = listOf(big, busy, quiet)
    private val links = listOf(video(big), video(busy), video(busy), video(busy), video(quiet), video(quiet), video(null), video(null))
    private val all = people(links, creators)

    private fun names(list: List<Person>) = list.map { it.key?.let { _ -> it.name } ?: "?" }

    @Test fun order() {
        assertEquals(listOf("busy", "Anu", "big", "?"), names(sortPeople(all, CreatorSort.SAVED)))
        assertEquals(listOf("big", "busy", "Anu", "?"), names(sortPeople(all, CreatorSort.FOLLOWERS)))
        assertEquals(listOf("Anu", "big", "busy", "?"), names(sortPeople(all, CreatorSort.NAME)))
    }

    // Restored from CreatorSortTest (commit 3e9cbe3): search by handle or name, without case.
    @Test fun searchMatchesHandleOrName_i07() {
        val named = people(listOf(video(big)), listOf(big.copy(displayName = "Big Rao")))
        assertEquals(listOf("Big Rao"), names(matching(named, " RAO ")))
        assertEquals(listOf("Big Rao"), names(matching(named, "BIG")))
        assertEquals(listOf("busy"), names(matching(all, "BU")))
        assertEquals(emptyList<String>(), names(matching(all, "  ")))
    }

    @Test fun followers() {
        val scale = followerScale(all)!!
        assertEquals(all, filterPeople(all, null, scale))
        // Unknown counts stay while the low handle is at zero, and go when it moves.
        val small = KeptFollowers(0.0, 1_000.0, false).on(scale.stops)
        assertEquals(setOf("busy", "Anu", "?"), names(filterPeople(all, null, small)).toSet())
        val large = KeptFollowers(1_000_000.0, 5_000_000.0, true).on(scale.stops)
        assertEquals(listOf("big"), names(filterPeople(all, null, large)))
        assertNull(followerScale(people(listOf(video(quiet)), listOf(quiet))))
    }

    @Test fun joinedCreatorsAreOneAndOnlyVideosCount() {
        val a = creator("cook", 10, "YouTube", person = 1)
        val b = creator("cook_2", 20, "Instagram", person = 1)
        val shopOnly = creator("shop", 9)
        val list = people(listOf(video(a), video(a), video(b), video(shopOnly, category = LinkCategory.PRODUCT)), listOf(a, b, shopOnly))
        val one = list.single()
        assertEquals(listOf("YouTube", "Instagram"), one.apps)
        assertEquals(20L, one.followers)
        assertEquals(1, filterPeople(list, "instagram", null).size)
        // Either id opens the joined person; a creator without videos still has a page.
        val links = listOf(video(a), video(b))
        assertEquals(2, findPerson(links, listOf(a, b), b.id)!!.videos.size)
        assertEquals(0, findPerson(links, listOf(a, b, shopOnly), shopOnly.id)!!.videos.size)
        assertNull(findPerson(links, listOf(a, b), "youtube:nobody"))
    }
}
