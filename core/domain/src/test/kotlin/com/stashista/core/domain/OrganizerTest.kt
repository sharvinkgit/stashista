package com.stashista.core.domain

import com.stashista.core.model.AiAnswer
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiStop
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.TagSource
import com.stashista.core.model.fake.FakeAiJobs
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PARITY J08, J09: organize without AI by rules; the AI seam takes batches of 20; one run at a time. */
class OrganizerTest {
    private val env = SortEnv()

    private fun TestScope.organizer(ai: FakeAiJobs? = null) =
        DefaultLinkOrganizer(this, env.links, env.folders, ai, env.now)

    @Test
    fun rulesTagNeverSortedLinksAndLeaveThemOpenForAi() = runTest {
        val id = env.add("https://a.example/1", "Easy pasta recipe", "Websites/a.example")
        val organizer = organizer()
        assertTrue(organizer.organizeNew())
        advanceUntilIdle()
        val link = env.row(id)
        assertEquals(listOf("Websites/Recipes"), env.tags(link))
        assertEquals(TagSource.RULE, link.tags.single().source)
        assertEquals("Websites/a.example", link.folderPath)
        assertNull(link.aiSortedAt) // still eligible for AI later
        assertEquals(listOf(id), env.links.unsortedIds())
        val state = organizer.state.value
        assertEquals(false, state.running)
        assertEquals(1, state.done)
        assertEquals(1, state.total)
        assertEquals(1, state.placed)
        assertFalse(state.usedAi)
        assertNull(state.stop)
    }

    @Test
    fun onlyNeverSortedLinksAreTouched() = runTest {
        val sorted = env.add("https://a.example/1", "pasta recipe") { it.copy(aiSortedAt = 5) }
        val placed = env.add("https://a.example/2", "pasta recipe") { it.copy(userSorted = true) }
        val fresh = env.add("https://a.example/3", "pasta recipe")
        val organizer = organizer()
        organizer.organizeNew()
        advanceUntilIdle()
        assertTrue(env.row(sorted).tags.isEmpty())
        assertTrue(env.row(placed).tags.isEmpty())
        assertEquals(1, env.tags(env.row(fresh)).size)
        assertEquals(1, organizer.state.value.total)
    }

    @Test
    fun aFolderRunOnlyCoversThatFolderAndBelow() = runTest {
        val inside = env.add("https://a.example/1", "pasta recipe", "Websites/Food/Italian")
        val outside = env.add("https://a.example/2", "pasta recipe", "Websites/Other")
        organizer().organizeNew("websites/food")
        advanceUntilIdle()
        assertEquals(1, env.row(inside).tags.size)
        assertTrue(env.row(outside).tags.isEmpty())
    }

    @Test
    fun aMisplacedMainFolderIsRepairedButCustomOrUserFoldersAreNot() = runTest {
        val product = env.add("https://shop.example/p", "Plain item", "Social/Instagram", LinkCategory.PRODUCT)
        val custom = env.add("https://shop.example/q", "Plain item", "My Wishlist", LinkCategory.PRODUCT)
        val placed = env.add("https://shop.example/r", "Plain item", "Social/Instagram", LinkCategory.PRODUCT) { it.copy(userSorted = true) }
        val organizer = organizer()
        organizer.organizeNew()
        advanceUntilIdle()
        assertEquals("Shopping/Products", env.row(product).folderPath)
        assertEquals("My Wishlist", env.row(custom).folderPath)
        assertEquals("Social/Instagram", env.row(placed).folderPath)
        assertEquals(1, organizer.state.value.placed)
    }

    @Test
    fun nothingToDoEndsCleanly() = runTest {
        val organizer = organizer()
        assertTrue(organizer.organizeNew())
        advanceUntilIdle()
        assertEquals(0, organizer.state.value.total)
        assertFalse(organizer.state.value.running)
    }

    @Test
    fun onlyOneRunAtATime() = runTest {
        env.add("https://a.example/1", "pasta recipe")
        val organizer = organizer()
        assertTrue(organizer.organizeNew())
        assertTrue(organizer.state.value.running)
        assertFalse(organizer.organizeNew())
        assertFalse(organizer.sendToAi(listOf(1)))
        advanceUntilIdle()
        assertTrue(organizer.organizeNew())
    }

    @Test
    fun aBadLinkDoesNotStopTheRun() = runTest {
        val gone = env.add("https://a.example/1", "pasta recipe")
        val ok = env.add("https://a.example/2", "pasta recipe")
        val organizer = organizer()
        organizer.sendToAi(listOf(gone + 100, ok))
        advanceUntilIdle()
        assertEquals(1, env.row(ok).tags.size)
        assertEquals(false, organizer.state.value.running)
    }

    // --- the AI seam -------------------------------------------------------------------------------------

    @Test
    fun aiAnswersAreAppliedAdditivelyAndMarkTheLinkSorted() = runTest {
        val ai = FakeAiJobs().apply { ready.value = true }
        val answered = env.add("https://a.example/1", "Some page", "Websites/a.example")
        val unanswered = env.add("https://a.example/2", "pasta recipe", "Websites/a.example")
        ai.answers[answered] = AiAnswer(folders = listOf("Websites/Gardening", "Websites/Travel"), title = "AI title")
        val organizer = organizer(ai)
        organizer.organizeNew()
        advanceUntilIdle()
        val link = env.row(answered)
        assertEquals(listOf("Websites/Gardening", "Websites/Travel"), env.tags(link))
        assertTrue(link.tags.all { it.source == TagSource.AI })
        assertNotNull(link.aiSortedAt)
        assertEquals("Some page", link.title) // text is filled only by "Send to AI"
        // no answer: rules, and the link stays unsorted
        assertEquals(listOf("Websites/Recipes"), env.tags(env.row(unanswered)))
        assertNull(env.row(unanswered).aiSortedAt)
        assertTrue(organizer.state.value.usedAi)
        assertEquals(1, ai.runs.size)
        assertEquals(AiJob.SORT, ai.runs.single().first)
    }

    @Test
    fun aiGetsBatchesOfTwenty() = runTest {
        val ai = FakeAiJobs().apply { ready.value = true }
        repeat(45) { env.add("https://a.example/$it", "Quarterly report $it") }
        val organizer = organizer(ai)
        organizer.organizeNew()
        advanceUntilIdle()
        assertEquals(listOf(20, 20, 5), ai.runs.map { it.second.size })
        assertEquals(45, organizer.state.value.done)
        assertEquals(45, organizer.state.value.total)
    }

    @Test
    fun aiNotReadyOrNotWantedMeansNoAiCall() = runTest {
        val ai = FakeAiJobs() // ready = false
        env.add("https://a.example/1", "pasta recipe")
        organizer(ai).organizeNew()
        advanceUntilIdle()
        assertTrue(ai.runs.isEmpty())
        ai.ready.value = true
        organizer(ai).organizeNew(useAi = false) // "Sort on this phone"
        advanceUntilIdle()
        assertTrue(ai.runs.isEmpty())
    }

    @Test
    fun aiStopIsReportedAndTheRulesTakeOver() = runTest {
        val ai = FakeAiJobs().apply { ready.value = true; stop = AiStop.DailyLimit }
        val id = env.add("https://a.example/1", "pasta recipe")
        val organizer = organizer(ai)
        organizer.organizeNew()
        advanceUntilIdle()
        assertEquals(AiStop.DailyLimit, organizer.state.value.stop)
        assertEquals(listOf("Websites/Recipes"), env.tags(env.row(id)))
        assertFalse(organizer.state.value.usedAi)
    }

    @Test
    fun sendToAiAlsoTakesSortedLinksAndFillsOnlyTextTheUserDidNotEdit() = runTest {
        val ai = FakeAiJobs().apply { ready.value = true }
        val sorted = env.add("https://a.example/1", "Old", "Websites/a.example") { it.copy(aiSortedAt = 5) }
        val locked = env.add("https://a.example/2", "Mine", "Websites/a.example") { it.copy(titleLocked = true, description = "Mine too") }
        ai.answers[sorted] = AiAnswer(title = "New", description = "About it", folders = listOf("Websites/Gardening"))
        ai.answers[locked] = AiAnswer(title = "Other", description = "Other text", folders = listOf("Websites/Gardening"))
        organizer(ai).sendToAi(listOf(sorted, locked))
        advanceUntilIdle()
        assertEquals("New", env.row(sorted).title)
        assertEquals("About it", env.row(sorted).description)
        assertEquals(listOf("Websites/Gardening"), env.tags(env.row(sorted)))
        assertEquals("Mine", env.row(locked).title)
        assertEquals("Mine too", env.row(locked).description)
        assertEquals(1, ai.runs.size)
    }

    @Test
    fun sendToAiWithoutAiSaysSoAndUsesRules() = runTest {
        val id = env.add("https://a.example/1", "pasta recipe") { it.copy(aiSortedAt = 5) }
        val organizer = organizer(null)
        organizer.sendToAi(listOf(id))
        advanceUntilIdle()
        assertEquals(AiStop.SwitchedOff, organizer.state.value.stop)
        assertEquals(listOf("Websites/Recipes"), env.tags(env.row(id)))
    }
}
