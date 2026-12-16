package com.stashista.core.data

import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.ModelList
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AiStoreTest {
    private suspend fun Env.queued(url: String): AiItem {
        val id = links.save(link(url)).id
        return AiItem(id, "key:$url", url, "t", "d", "x", LinkCategory.WEBSITE, listOf("A"))
    }

    @Test
    fun cacheFindsAnAnswerFromAnyListedModel_andIgnoresOtherVersions() = envTest { e ->
        e.aiStore.putCached("k", AiJob.SORT, 1, "fallback", "ans")
        assertEquals("ans", e.aiStore.cached("k", AiJob.SORT, 1, listOf("main", "fallback")))
        assertNull(e.aiStore.cached("k", AiJob.SORT, 2, listOf("fallback")))
        assertNull(e.aiStore.cached("k", AiJob.PRICE, 1, listOf("fallback")))
        assertNull(e.aiStore.cached("k", AiJob.SORT, 1, emptyList()))
    }

    @Test
    fun requestsAreCountedBeforeSendingAndStopAtTheLimit() = envTest { e ->
        assertTrue(e.aiStore.tryUseRequest("d1", "groq", 2))
        assertTrue(e.aiStore.tryUseRequest("d1", "groq", 2))
        assertFalse(e.aiStore.tryUseRequest("d1", "groq", 2))
        assertTrue(e.aiStore.tryUseRequest("d2", "groq", 2))
        assertEquals(2, e.aiStore.observeRequests("d1").first())
        assertEquals(0, e.aiStore.observeRequests("d3").first())
        e.aiStore.addTokens("d1", "groq", 50); e.aiStore.addTokens("d1", "groq", 5)
        val tokens = e.db.read { d -> d.rawQuery("SELECT tokens FROM ai_usage WHERE day='d1'", null).use { it.moveToFirst(); it.getInt(0) } }
        assertEquals(55, tokens)
    }

    @Test
    fun modelListsAreKeptPerProvider() = envTest { e ->
        assertNull(e.aiStore.models("groq"))
        e.aiStore.putModels("groq", ModelList(listOf("a", "b"), 7))
        e.aiStore.putModels("groq", ModelList(listOf("c"), 9))
        assertEquals(ModelList(listOf("c"), 9), e.aiStore.models("groq"))
    }

    @Test
    fun theQueueHoldsOneRowPerLinkAndJobAndKeepsAttempts() = envTest { e ->
        val item = e.queued("https://a.example/1")
        e.aiStore.enqueue(item, AiJob.SORT)
        e.aiStore.retryAfter(listOf(item.linkId), AiJob.SORT, until = 100, countsAsAttempt = true)
        e.aiStore.enqueue(item.copy(title = "new"), AiJob.SORT)
        e.aiStore.enqueue(item, AiJob.PRICE)
        assertEquals(2L, e.count("ai_queue"))
        assertTrue(e.aiStore.nextBatch(AiJob.SORT, 10, now = 50).isEmpty())
        val batch = e.aiStore.nextBatch(AiJob.SORT, 10, now = 100)
        assertEquals(1, batch.single().attempts)
        assertEquals("new", batch.single().item.title)
    }

    @Test
    fun savingAgainKeepsTheAttemptsOfALinkAlreadyWaiting() = envTest { e ->
        val item = e.queued("https://a.example/2")
        e.links.save(link("https://a.example/2"), forAi = item)
        e.aiStore.retryAfter(listOf(item.linkId), AiJob.SORT, until = 0, countsAsAttempt = true)
        e.links.save(link("https://a.example/2"), forAi = item.copy(title = "again"))
        val row = e.aiStore.nextBatch(AiJob.SORT, 10, now = 1).single()
        assertEquals(1, row.attempts)
        assertEquals("again", row.item.title)
    }

    @Test
    fun enqueueForADeletedLinkDoesNothing() = envTest { e ->
        e.aiStore.enqueue(AiItem(999, "k", "u", "t", "d", "x", LinkCategory.WEBSITE, emptyList()), AiJob.SORT)
        assertEquals(0L, e.count("ai_queue"))
    }

    @Test
    fun retryWithoutAnAttemptDoesNotCount_nextDueIsTheEarliest_finishRemoves() = envTest { e ->
        val a = e.queued("https://a.example/1"); val b = e.queued("https://a.example/2")
        assertNull(e.aiStore.nextDue())
        e.aiStore.enqueue(a, AiJob.SORT); e.aiStore.enqueue(b, AiJob.SORT)
        assertEquals(0L, e.aiStore.nextDue())
        e.aiStore.retryAfter(listOf(a.linkId), AiJob.SORT, 500, countsAsAttempt = false)
        e.aiStore.retryAfter(listOf(b.linkId), AiJob.SORT, 300, countsAsAttempt = true)
        assertEquals(300L, e.aiStore.nextDue())
        assertEquals(0, e.aiStore.nextBatch(AiJob.SORT, 10, 500).first { it.item.linkId == a.linkId }.attempts)
        e.aiStore.finish(listOf(a.linkId, b.linkId), AiJob.SORT)
        assertEquals(0L, e.count("ai_queue"))
        assertNull(e.aiStore.nextDue())
    }

    @Test
    fun batchesAreLimitedAndInTheOrderTheyWereAdded() = envTest { e ->
        val items = (1..3).map { e.queued("https://a.example/$it") }
        items.forEach { e.aiStore.enqueue(it, AiJob.SORT) }
        assertEquals(items.take(2).map { it.linkId }, e.aiStore.nextBatch(AiJob.SORT, 2, 0).map { it.item.linkId })
    }

    @Test
    fun theCacheKeepsOnlyTheNewest10000() = envTest { e ->
        e.db.write("ai_cache") { d ->
            for (i in 1..10_000) d.execSQL("INSERT INTO ai_cache VALUES('k$i','SORT',1,'m','a',$i)")
        }
        e.aiStore.putCached("new", AiJob.SORT, 1, "m", "a")
        assertEquals(10_000L, e.count("ai_cache"))
        assertNull(e.aiStore.cached("k1", AiJob.SORT, 1, listOf("m")))
        assertEquals("a", e.aiStore.cached("new", AiJob.SORT, 1, listOf("m")))
    }

    @Test
    fun wakeMakesWaitingRowsDueNowAndKeepsAttemptsAndTheUserTitleFlag() = envTest { e ->
        val a = e.queued("https://a.example/1").copy(userTitle = true)
        val b = e.queued("https://b.example/1")
        e.aiStore.enqueue(a, AiJob.SORT); e.aiStore.enqueue(b, AiJob.SORT)
        e.aiStore.retryAfter(listOf(a.linkId), AiJob.SORT, 10_000, countsAsAttempt = true)
        e.aiStore.retryAfter(listOf(b.linkId), AiJob.SORT, 50, countsAsAttempt = false)
        e.aiStore.wake(AiJob.SORT, 1_000)
        val due = e.aiStore.nextBatch(AiJob.SORT, 10, 1_000)
        assertEquals(2, due.size)
        assertEquals(1, due.single { it.item.linkId == a.linkId }.attempts)
        assertTrue(due.single { it.item.linkId == a.linkId }.item.userTitle)
        assertFalse(due.single { it.item.linkId == b.linkId }.item.userTitle)
        assertEquals(50L, e.aiStore.nextDue()) // a row already due keeps its earlier time
    }
}
