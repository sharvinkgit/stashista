package com.stashista.core.data

import app.cash.turbine.test
import com.stashista.core.model.Creator
import com.stashista.core.model.CreatorSite
import com.stashista.core.model.MatchStrength
import com.stashista.core.model.SiteKind
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CreatorRepositoryTest {

    private fun creator(handle: String, platform: String = "instagram", followers: Long? = null, avatar: String? = null, name: String? = null, updated: Long = 1) =
        Creator("$platform:$handle", platform, handle, name, "https://$platform.example/$handle", avatar, followers, updatedAt = updated)

    private fun site(creatorId: String, domain: String, byUser: Boolean = false, kind: SiteKind = SiteKind.SHOP) =
        CreatorSite(0, creatorId, "https://$domain/", domain, kind, byUser)

    @Test
    fun anUnknownValueNeverReplacesAKnownOne_i05() = envTest { e ->
        e.creators.upsert(creator("anna", followers = 5_000, avatar = "https://img/a.jpg", name = "Anna", updated = 100))
        e.creators.upsert(creator("anna", followers = null, avatar = null, name = " ", updated = 50))
        val got = e.creators.get("instagram:anna")!!
        assertEquals(5_000L, got.followers)
        assertEquals("https://img/a.jpg", got.avatarUrl)
        assertEquals("Anna", got.displayName)
        assertEquals(100L, got.updatedAt)
        e.creators.upsert(creator("anna", followers = 6_000))
        assertEquals(6_000L, e.creators.get("instagram:anna")!!.followers)
    }

    @Test
    fun anUpdateKeepsTheSitesOfTheCreator() = envTest { e ->
        e.creators.upsert(creator("anna"))
        e.creators.putSites("instagram:anna", listOf(site("instagram:anna", "shop.example")))
        e.creators.upsert(creator("anna", followers = 10))
        assertEquals(1L, e.count("creator_sites"))
    }

    @Test
    fun savedCountsFollowTheLinks() = envTest { e ->
        e.creators.observeSavedCounts().test {
            assertEquals(emptyMap<String, Int>(), awaitItem())
            e.links.save(link("https://a.example/1").copy(creatorId = "instagram:anna"))
            assertEquals(mapOf("instagram:anna" to 1), awaitItem())
            e.links.save(link("https://a.example/2").copy(creatorId = "instagram:anna"))
            assertEquals(mapOf("instagram:anna" to 2), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun needingRefreshIsTheStalestFirstUpToTheLimit() = envTest { e ->
        e.creators.upsert(creator("old", updated = 10))
        e.creators.upsert(creator("older", updated = 5))
        e.creators.upsert(creator("fresh", updated = 500))
        assertEquals(listOf("instagram:older", "instagram:old"), e.creators.needingRefresh(100, 10).map { it.id })
        assertEquals(listOf("instagram:older"), e.creators.needingRefresh(100, 1).map { it.id })
    }

    @Test
    fun aMatchQuestionIsOpenUntilAnswered_andTheOrderOfTheTwoDoesNotMatter() = envTest { e ->
        e.creators.upsert(creator("anna"))
        e.creators.upsert(creator("anna", platform = "youtube"))
        e.creators.suggestMatch("youtube:anna", "instagram:anna", MatchStrength.NAME)
        e.creators.suggestMatch("instagram:anna", "youtube:anna", MatchStrength.STRONG)
        e.creators.suggestMatch("instagram:anna", "instagram:anna", MatchStrength.STRONG) // itself: ignored
        assertEquals(1L, e.count("creator_matches"))
        e.creators.observeOpenMatches().test {
            val m = awaitItem().single()
            assertEquals(MatchStrength.STRONG, m.strength)
            assertEquals("instagram:anna", m.a.id)
            assertEquals("youtube:anna", m.b.id)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aNoAnswerIsRememberedAndTheQuestionIsNotAskedAgain() = envTest { e ->
        e.creators.upsert(creator("anna"))
        e.creators.upsert(creator("anna", platform = "youtube"))
        e.creators.suggestMatch("instagram:anna", "youtube:anna", MatchStrength.NAME)
        e.creators.answerMatch("youtube:anna", "instagram:anna", same = false)
        e.creators.suggestMatch("instagram:anna", "youtube:anna", MatchStrength.STRONG)
        assertTrue(e.creators.observeOpenMatches().first().isEmpty())
        assertNull(e.creators.get("instagram:anna")!!.personId)
    }

    @Test
    fun aYesAnswerJoinsThem() = envTest { e ->
        e.creators.upsert(creator("anna"))
        e.creators.upsert(creator("anna", platform = "youtube"))
        e.creators.suggestMatch("instagram:anna", "youtube:anna", MatchStrength.NAME)
        e.creators.answerMatch("instagram:anna", "youtube:anna", same = true)
        val p = e.creators.get("instagram:anna")!!.personId
        assertNotNull(p)
        assertEquals(p, e.creators.get("youtube:anna")!!.personId)
    }

    @Test
    fun joiningAGroupBringsEveryoneAlong_andSeparateRemembersNoForTheOthers() = envTest { e ->
        listOf("instagram" to "a", "youtube" to "a", "tiktok" to "a", "x" to "other").forEach { (pl, h) -> e.creators.upsert(creator(h, platform = pl)) }
        e.creators.join("instagram:a", "youtube:a")
        e.creators.join("tiktok:a", "youtube:a")
        val person = e.creators.get("instagram:a")!!.personId
        assertNotNull(person)
        assertEquals(person, e.creators.get("tiktok:a")!!.personId)
        assertNull(e.creators.get("x:other")!!.personId)

        e.creators.separate("tiktok:a")
        assertNull(e.creators.get("tiktok:a")!!.personId)
        assertEquals(person, e.creators.get("instagram:a")!!.personId)
        // asking again is not allowed: the answer "No" is stored for both pairs
        e.creators.suggestMatch("tiktok:a", "instagram:a", MatchStrength.STRONG)
        e.creators.suggestMatch("tiktok:a", "youtube:a", MatchStrength.STRONG)
        assertEquals(2L, e.db.read { d -> d.rawQuery("SELECT COUNT(*) FROM creator_matches WHERE answer = 'NO'", null).use { it.moveToFirst(); it.getLong(0) } })

        e.creators.separate("youtube:a") // a group of one is no group
        assertNull(e.creators.get("instagram:a")!!.personId)
    }

    @Test
    fun putSitesReplacesTheFoundOnesAndKeepsTheOnesTheUserAdded() = envTest { e ->
        val id = "instagram:anna"
        e.creators.upsert(creator("anna"))
        e.creators.putSites(id, listOf(site(id, "old.example"), site(id, "mine.example", byUser = true)))
        e.creators.putSites(id, listOf(site(id, "new.example"), site(id, "mine.example"))) // auto never replaces the user's
        e.creators.observeSites(setOf(id)).test {
            val sites = awaitItem()
            assertEquals(setOf("mine.example", "new.example"), sites.map { it.domain }.toSet())
            assertTrue(sites.single { it.domain == "mine.example" }.addedByUser)
            assertTrue(!sites.single { it.domain == "new.example" }.addedByUser)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun deleteSiteRemovesOnlyThatOne_andSitesOfOthersAreNotShown() = envTest { e ->
        e.creators.upsert(creator("anna"))
        e.creators.upsert(creator("bob"))
        e.creators.putSites("instagram:anna", listOf(site("instagram:anna", "a.example"), site("instagram:anna", "b.example")))
        e.creators.putSites("instagram:bob", listOf(site("instagram:bob", "c.example")))
        e.creators.putSites("instagram:nobody", listOf(site("instagram:nobody", "z.example"))) // unknown creator: nothing stored
        assertEquals(3L, e.count("creator_sites"))
        val first = e.creators.observeSites(setOf("instagram:anna")).first()
        assertEquals(2, first.size)
        e.creators.deleteSite(first[0].id)
        assertEquals(2L, e.count("creator_sites"))
    }

    @Test
    fun aPairIsOrderedByUtf8BytesSoTheTableCheckHolds() = envTest { e ->
        val wide = "x:\uFF5E" // UTF-8 EF BD 9E; as UTF-16 it sorts after the pair below
        val astral = "x:\uD83D\uDE00" // UTF-8 F0 9F 98 80, UTF-16 starts D83D
        e.creators.upsert(creator("\uFF5E", platform = "x"))
        e.creators.upsert(creator("\uD83D\uDE00", platform = "x"))
        e.creators.suggestMatch(astral, wide, MatchStrength.NAME)
        e.creators.answerMatch(wide, astral, same = true)
        assertEquals(1L, e.count("creator_matches"))
        assertNotNull(e.creators.get(wide)!!.personId)
    }
}
