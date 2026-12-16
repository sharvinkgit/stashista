package com.stashista.core.domain

import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakePendingRepository
import com.stashista.core.model.fake.fakeLink
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** PARITY B01, B08, B09: the database decides; the memory map only saves a lookup and is always confirmed. */
class DuplicateGuardTest {
    private val pending = FakePendingRepository()
    private val links = FakeLinkRepository(pending)
    private val guard = DuplicateGuard(links, pending)

    private suspend fun stored(url: String, title: String = "T") =
        links.save(fakeLink(url, title).copy(canonicalKey = CanonicalKeys.keyOf(url))).id

    private suspend fun check(url: String) = guard.check(url, CanonicalKeys.keyOf(url))

    @Test
    fun aStoredLinkIsFoundByKeyEvenWhenWrittenDifferently() = runTest {
        val id = stored("https://example.com/a", "Alpha")
        assertEquals(DuplicateGuard.Verdict.Saved(id, "Alpha"), check("https://www.example.com/a?utm_source=x"))
    }

    @Test
    fun aWaitingLinkIsFoundByKey() = runTest {
        pending.add("https://example.com/a", null, null)
        assertEquals(DuplicateGuard.Verdict.Waiting, check("https://m.example.com/a/"))
        assertEquals(DuplicateGuard.Verdict.New, check("https://example.com/b"))
    }

    @Test
    fun differentPostsOfOneSiteAreNotDuplicates() = runTest {
        stored("https://www.instagram.com/reel/AAA111/")
        assertIs<DuplicateGuard.Verdict.New>(check("https://www.instagram.com/reel/BBB222/"))
        assertIs<DuplicateGuard.Verdict.Saved>(check("https://www.instagram.com/p/AAA111/"))
    }

    @Test
    fun deleteThenSaveAgain_b09() = runTest {
        val url = "https://example.com/a"
        val id = stored(url)
        guard.warmUp()
        assertIs<DuplicateGuard.Verdict.Saved>(check(url)) // from the memory map, confirmed by ID
        links.delete(listOf(id))
        // Even before the announcement of the deleted key arrived, the stale map entry is not believed.
        assertIs<DuplicateGuard.Verdict.New>(check(url))
    }

    @Test
    fun deletedKeysAreForgottenWhenTracked() = runTest {
        val url = "https://example.com/a"
        val id = stored(url)
        guard.warmUp()
        val job = guard.track(backgroundScope)
        testScheduler.runCurrent()
        links.delete(listOf(id))
        testScheduler.runCurrent()
        stored(url, "Again")
        assertEquals("Again", (check(url) as DuplicateGuard.Verdict.Saved).title)
        job.cancel()
    }

    @Test
    fun aLinkSavedAtOnceAfterDeletingIsNotMistakenForTheOldOne() = runTest {
        val url = "https://example.com/a"
        val old = stored(url, "Old")
        guard.remember(CanonicalKeys.keyOf(url), old)
        links.delete(listOf(old))
        val new = stored(url, "New")
        assertEquals(DuplicateGuard.Verdict.Saved(new, "New"), check(url))
    }
}
