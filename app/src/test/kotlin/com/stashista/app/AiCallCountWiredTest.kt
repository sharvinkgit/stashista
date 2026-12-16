package com.stashista.app

import com.stashista.core.ai.DefaultAiJobs
import com.stashista.core.ai.ModelPick
import com.stashista.core.domain.AiQueueWorker
import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiLimits
import com.stashista.core.model.AiProvider
import com.stashista.core.model.AiReply
import com.stashista.core.model.AiRequest
import com.stashista.core.model.AiText
import com.stashista.core.model.AppSettings
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.ModelList
import com.stashista.core.model.fake.FakeAiKeyRepository
import com.stashista.core.model.fake.FakeAiStore
import com.stashista.core.model.fake.FakeFolderRepository
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakeSettingsRepository
import com.stashista.core.model.fake.fakeLink
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

/** PARITY J05, J09 (owner P3-06): the real jobs and queue worker with a counting provider. */
class AiCallCountWiredTest {
    private val now = 1_700_000_000_000L
    private val calls = mutableListOf<AiRequest>()
    private val provider = object : AiProvider {
        override val id = "groq"
        override val keyPageUrl = "https://example.invalid"
        override suspend fun listModels(key: String): AiReply<List<String>> = AiReply.Ok(listOf(ModelPick.QWEN3), AiLimits())
        override suspend fun complete(key: String, request: AiRequest, mayRepeat: suspend () -> Boolean): AiReply<AiText> {
            calls += request
            val numbers = Regex(""""n":(\d+)""").findAll(request.user).map { it.groupValues[1] }
            return AiReply.Ok(AiText("""{"results":[${numbers.joinToString(",") { """{"n":$it,"title":"T$it"}""" }}]}""", 10), AiLimits())
        }
    }

    @Test
    fun twentyNewLinksAreAtMostTwoCallsAndTheSameAgainNone() = runTest {
        val links = FakeLinkRepository(now = { now })
        val folders = FakeFolderRepository(links) { now }
        val store = FakeAiStore { now }
        val keys = FakeAiKeyRepository().also { it.add("groq", "k", "gsk_test") }
        store.putModels("groq", ModelList(listOf(ModelPick.QWEN3), now))
        val jobs = DefaultAiJobs(provider, keys, store, FakeSettingsRepository(AppSettings(aiOn = true, aiDailyLimit = 100)), now = { now }, today = { "2026-12-16" })
        val worker = AiQueueWorker(store, jobs, links, folders, now = { now })

        suspend fun queueAll(): List<Long> {
            val ids = (1..20).map { i -> links.findByKey("https://s$i.example/a")?.id ?: links.save(fakeLink("https://s$i.example/a", "S$i")).id }
            ids.forEach { id ->
                links.mutate(id) { it.copy(aiSortedAt = null) }
                val l = links.get(id)!!
                store.enqueue(AiItem(id, l.canonicalKey, l.url, l.title, "", "page text $id", LinkCategory.WEBSITE, listOf(l.folderPath)), AiJob.SORT)
            }
            return ids
        }

        queueAll()
        assertNull(worker.drain())
        assertTrue("first round: ${calls.size}", calls.size in 1..2)
        val first = calls.size
        queueAll()
        assertNull(worker.drain())
        assertEquals("the same links again must come from the cache", first.toLong(), calls.size.toLong())
    }
}
