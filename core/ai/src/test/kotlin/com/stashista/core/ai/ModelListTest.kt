package com.stashista.core.ai

import com.stashista.core.model.AiReply
import com.stashista.core.model.ModelList
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ModelListTest {
    private val s = TestServer()

    @After
    fun close() = s.close()

    @Test
    fun onlyActiveChatModelsComeBackSortedAndWithoutDuplicates() = runTest {
        s.reply(
            200,
            """{"data":[
              {"id":"openai/gpt-oss-20b","active":true},
              {"id":"whisper-large-v3","active":true},
              {"id":"llama-guard-4","active":true},
              {"id":"old-model","active":false},
              {"id":"meta/zeta","active":true,"input_modalities":["text"],"output_modalities":["text"]},
              {"id":"meta/audio-out","active":true,"output_modalities":["audio"]},
              {"id":"openai/gpt-oss-20b"},
              {"id":"allam-2-7b"}]}""",
        )
        val ok = assertIs<AiReply.Ok<List<String>>>(s.provider.listModels("gsk_k"))
        assertEquals(listOf("allam-2-7b", "meta/zeta", "openai/gpt-oss-20b"), ok.value)
        val r = s.server.takeRequest()
        assertEquals("GET", r.method)
        assertEquals("/openai/v1/models", r.url.encodedPath)
        assertEquals("Bearer gsk_k", r.headers["Authorization"])
    }

    @Test
    fun anEmptyOrBrokenListIsBadAnswerAndErrorsAreMapped() = runTest {
        s.reply(200, """{"data":[{"id":"whisper-1"}]}""")
        assertEquals(AiReply.BadAnswer, s.provider.listModels("k"))
        s.reply(200, "<html>")
        assertEquals(AiReply.BadAnswer, s.provider.listModels("k"))
        s.reply(401)
        assertEquals(AiReply.KeyRejected, s.provider.listModels("k"))
        s.reply(429, "{}", "retry-after" to "5")
        assertEquals(AiReply.RateLimited(TestServer.NOW + 5_000), s.provider.listModels("k"))
    }

    @Test
    fun theListIsReadAgainAfter24HoursButNotMoreOftenThanEvery10Minutes() {
        val day = ModelPick.LIST_MAX_AGE_MS
        val fresh = ModelList(listOf("a"), checkedAt = 0)
        assertFalse(ModelPick.listDue(fresh, null, now = day))
        assertTrue(ModelPick.listDue(fresh, null, now = day + 1))
        assertFalse(ModelPick.listDue(fresh, lastTryAt = day, now = day + 9 * 60_000))
        assertTrue(ModelPick.listDue(fresh, lastTryAt = day, now = day + 10 * 60_000 + 1))
        assertTrue(ModelPick.listDue(null, null, now = 5))
        assertTrue(ModelPick.listDue(ModelList(emptyList(), 5), null, now = 6))
        assertFalse(ModelPick.listDue(null, lastTryAt = 5, now = 6))
    }
}
