package com.stashista.core.domain

import com.stashista.core.model.Creator
import com.stashista.core.model.MatchStrength
import com.stashista.core.model.fake.FakeCreatorRepository
import com.stashista.core.model.fake.FakeLinkRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PHASE4_DESIGN 8, PARITY I05: which creators may be one person. */
class CreatorMatchTest {
    private fun ig(handle: String, bio: List<String> = emptyList(), name: String? = null) =
        Creator("instagram:${handle.lowercase()}", "Instagram", handle, name, "https://www.instagram.com/$handle/", bioLinks = bio)

    private fun yt(handle: String, bio: List<String> = emptyList(), name: String? = null) =
        Creator("youtube:${handle.lowercase()}", "YouTube", handle, name, "https://www.youtube.com/@$handle", bioLinks = bio)

    private fun tt(handle: String) = Creator("tiktok:$handle", "TikTok", handle, null, "https://www.tiktok.com/@$handle")

    @Test
    fun strongWhenOneProfileLinksToTheOther_inBothDirections() {
        val a = ig("ana", bio = listOf("https://www.youtube.com/@channelone"))
        val b = yt("channelone")
        assertEquals(MatchStrength.STRONG, CreatorMatcher.suggestions(listOf(a, b)).single().strength)
        val c = ig("zed")
        val d = yt("otherchannel", bio = listOf("https://instagram.com/zed"))
        assertEquals(MatchStrength.STRONG, CreatorMatcher.suggestions(listOf(c, d)).single().strength)
    }

    @Test
    fun dotsAndUnderscoresDoNotMatter() {
        assertEquals(MatchStrength.NAME, CreatorMatcher.suggestions(listOf(ig("asha.k"), tt("asha_k"))).single().strength)
    }

    @Test
    fun oneEditApartMatchesFromSixCharacters() {
        assertEquals(1, CreatorMatcher.suggestions(listOf(ig("ashak1"), tt("ashak2"))).size)
        assertTrue(CreatorMatcher.suggestions(listOf(ig("ab"), tt("ac"))).isEmpty())
        assertTrue(CreatorMatcher.suggestions(listOf(ig("ashak"), tt("ashax"))).isEmpty()) // 5 characters
    }

    @Test
    fun equalLongDisplayNamesMatchButShortOnesDoNot() {
        assertEquals(1, CreatorMatcher.suggestions(listOf(ig("one", name = "Chef Ana"), tt("two").copy(displayName = "chef-ana"))).size)
        assertTrue(CreatorMatcher.suggestions(listOf(ig("one", name = "Ann"), tt("two").copy(displayName = "Ann"))).isEmpty())
    }

    @Test
    fun samePlatformNeverMatches() {
        assertTrue(CreatorMatcher.suggestions(listOf(ig("asha.k"), ig("asha_k"))).isEmpty())
    }

    @Test
    fun aStrongLinkBeatsAName() {
        val a = ig("ana", bio = listOf("https://www.youtube.com/@ana"))
        assertEquals(MatchStrength.STRONG, CreatorMatcher.suggestions(listOf(a, yt("ana"))).single().strength)
    }

    @Test
    fun anAnsweredNoIsNotSuggestedAgain() = runTest {
        val links = FakeLinkRepository()
        val creators = FakeCreatorRepository(links)
        val a = ig("asha.k")
        val b = tt("asha_k")
        creators.upsert(a)
        creators.upsert(b)
        suspend fun ask() = CreatorMatcher.suggestions(creators.observeAll().first()).forEach { creators.suggestMatch(it.a.id, it.b.id, it.strength) }
        ask()
        assertEquals(1, creators.observeOpenMatches().first().size)
        creators.answerMatch(a.id, b.id, same = false)
        ask()
        assertTrue(creators.observeOpenMatches().first().isEmpty())
    }
}
