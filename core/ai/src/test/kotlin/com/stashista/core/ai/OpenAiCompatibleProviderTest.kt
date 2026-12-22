package com.stashista.core.ai

import com.stashista.core.model.AiReply
import com.stashista.core.model.AiRequest
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest


import org.json.JSONObject
import org.junit.After
import org.junit.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class OpenAiCompatibleProviderTest {
    private val s = TestServer(timeoutMs = 300)

    @After
    fun close() = s.close()

    private fun req(model: String = "qwen/qwen3.8-27b", json: Boolean = true) =
        AiRequest(model, "sys", "usr", maxTokens = 300, json = json, temperature = 0.2)

    @Test
    fun anAnswerCarriesTextTokensAndLimits() = runTest {
        s.reply(
            200, s.chatOk("hello", 77),
            "x-ratelimit-remaining-requests" to "0", "x-ratelimit-remaining-tokens" to "900",
            "x-ratelimit-reset-requests" to "1m26.4s", "x-ratelimit-reset-tokens" to "250ms",
        )
        val ok = assertIs<AiReply.Ok<*>>(s.provider.complete("gsk_k", req()))
        assertEquals("hello", (ok.value as com.stashista.core.model.AiText).text)
        assertEquals(77, (ok.value as com.stashista.core.model.AiText).tokens)
        assertEquals(0, ok.limits.requestsLeft)
        assertEquals(900, ok.limits.tokensLeft)
        assertEquals(TestServer.NOW + 86_400, ok.limits.resetAt) // the used-up limit decides
    }

    @Test
    fun theRequestHasTheRightHeadersAndBody() = runTest {
        s.reply(200, s.chatOk())
        s.provider.complete("gsk_secret", req())
        val r = s.server.takeRequest()
        assertEquals("/openai/v1/chat/completions", r.url.encodedPath)
        assertEquals("Bearer gsk_secret", r.headers["Authorization"])
        assertEquals("application/json", r.headers["Accept"])
        assertEquals("Stashista", r.headers["User-Agent"])
        val body = JSONObject(r.body!!.utf8())
        assertEquals("qwen/qwen3.8-27b", body.getString("model"))
        assertEquals("json_object", body.getJSONObject("response_format").getString("type"))
        assertEquals("none", body.getString("reasoning_effort"))
        assertEquals(300, body.getInt("max_completion_tokens"))
        assertEquals(0.2, body.getDouble("temperature"))
        assertEquals("system", body.getJSONArray("messages").getJSONObject(0).getString("role"))
        assertFalse("gsk_secret" in r.url.toString() || "gsk_secret" in r.body!!.utf8())
    }

    @Test
    fun plainTextJobsSendNoJsonMode() = runTest {
        s.reply(200, s.chatOk("OK"))
        s.provider.complete("k", req(model = "allam-2-7b", json = false))
        val body = JSONObject(s.server.takeRequest().body!!.utf8())
        assertFalse(body.has("response_format"))
        assertFalse(body.has("reasoning_effort"))
    }

    @Test
    fun badKeyIs401And403() = runTest {
        s.reply(401, s.error("invalid_api_key"))
        assertEquals(AiReply.KeyRejected, s.provider.complete("k", req()))
        s.reply(403, s.error("invalid_api_key", "bad"))
        assertEquals(AiReply.KeyRejected, s.provider.complete("k", req()))
    }

    @Test
    fun aModelProblemIsNotAKeyProblem() = runTest {
        s.reply(404, s.error("model_not_found"))
        assertEquals(AiReply.ModelUnavailable, s.provider.complete("k", req()))
        s.reply(403, s.error("model_permission_blocked_project"))
        assertEquals(AiReply.ModelUnavailable, s.provider.complete("k", req()))
        s.reply(400, s.error("model_decommissioned"))
        assertEquals(AiReply.ModelUnavailable, s.provider.complete("k", req()))
    }

    @Test
    fun rateLimitUsesRetryAfterThenResetHeadersThenSixtySeconds() = runTest {
        s.reply(429, "{}", "retry-after" to "30")
        assertEquals(AiReply.RateLimited(TestServer.NOW + 30_000), s.provider.complete("k", req()))
        s.reply(429, "{}", "x-ratelimit-reset-tokens" to "7.5s")
        assertEquals(AiReply.RateLimited(TestServer.NOW + 7_500), s.provider.complete("k", req()))
        s.reply(429)
        assertEquals(AiReply.RateLimited(TestServer.NOW + 60_000, known = false), s.provider.complete("k", req()))
        s.reply(429, "{}", "retry-after" to "9999999")
        assertEquals(AiReply.RateLimited(TestServer.NOW + 86_400_000), s.provider.complete("k", req()))
    }

    @Test
    fun serverErrorsAndTimeoutsAreServerError() = runTest {
        s.reply(503)
        assertEquals(AiReply.ServerError, s.provider.complete("k", req()))
        assertEquals(AiReply.ServerError, s.provider.complete("k", req()))
    }

    @Test
    fun noConnectionIsOffline() = runTest {
        val dead = OpenAiCompatibleProvider({ throw IOException("no route to host") })
        assertEquals(AiReply.Offline, dead.complete("k", req()))
        s.close()
        assertEquals(AiReply.Offline, s.provider.complete("k", req()))
    }

    @Test
    fun anUnusableAnswerIsBadAnswer() = runTest {
        s.reply(200, "not json")
        assertEquals(AiReply.BadAnswer, s.provider.complete("k", req()))
        s.reply(200, """{"choices":[{"message":{"content":""}}]}""")
        assertEquals(AiReply.BadAnswer, s.provider.complete("k", req()))
        s.reply(200, """{"choices":[]}""")
        assertEquals(AiReply.BadAnswer, s.provider.complete("k", req()))
    }

    @Test
    fun aRejectedParameterIsDroppedAndTheCallRepeatedOnce() = runTest {
        s.reply(400, s.error("invalid_request_error", "reasoning_effort is not supported", "reasoning_effort"))
        s.reply(200, s.chatOk("ok"))
        assertIs<AiReply.Ok<*>>(s.provider.complete("k", req()))
        assertEquals(2, s.server.requestCount)
        s.server.takeRequest()
        assertFalse(JSONObject(s.server.takeRequest().body!!.utf8()).has("reasoning_effort"))
        // remembered: the next call does not send it at all
        s.reply(200, s.chatOk())
        s.provider.complete("k", req())
        assertFalse(JSONObject(s.server.takeRequest().body!!.utf8()).has("reasoning_effort"))
    }

    @Test
    fun jsonModeIsDroppedWhenRefused() = runTest {
        s.reply(400, s.error("invalid_request_error", "response_format json_object is not supported"))
        s.reply(200, s.chatOk())
        assertIs<AiReply.Ok<*>>(s.provider.complete("k", req(model = "allam-2-7b")))
        s.server.takeRequest()
        assertFalse(JSONObject(s.server.takeRequest().body!!.utf8()).has("response_format"))
    }

    @Test
    fun anUnrelated400IsNotRepeated() = runTest {
        s.reply(400, s.error("invalid_request_error", "messages too long"))
        assertEquals(AiReply.BadAnswer, s.provider.complete("k", req()))
        assertEquals(1, s.server.requestCount)
    }

    @Test
    fun aHugeAnswerIsReadOnlyUpToTheCap() = runTest {
        s.reply(200, s.chatOk("x".repeat(300 * 1024))) // valid JSON, but longer than 256 KiB
        assertEquals(AiReply.BadAnswer, s.provider.complete("k", req()))
    }

    @Test
    fun aFailedJsonCheckIsNotARefusalOfJsonMode() = runTest {
        s.reply(400, s.error("json_validate_failed", "Failed to generate JSON"))
        assertEquals(AiReply.BadAnswer, s.provider.complete("k", req()))
        assertEquals(1, s.server.requestCount)
        s.reply(200, s.chatOk())
        s.provider.complete("k", req())
        s.server.takeRequest()
        assertEquals("json_object", JSONObject(s.server.takeRequest().body!!.utf8()).getJSONObject("response_format").getString("type"))
    }

    @Test
    fun theRepeatIsAskedFirstAndCanBeRefused() = runTest {
        s.reply(400, s.error("invalid_request_error", "reasoning_effort is not supported"))
        var asked = 0
        val reply = s.provider.complete("k", req()) { asked++; false }
        assertEquals(AiReply.BadAnswer, reply)
        assertEquals(1, asked)
        assertEquals(1, s.server.requestCount)
    }

    @Test
    fun aParameterThatWasNotSentIsNotBlamed() = runTest {
        s.reply(400, s.error("invalid_request_error", "reasoning is not supported"))
        var asked = false
        assertEquals(AiReply.BadAnswer, s.provider.complete("k", req(model = "allam-2-7b")) { asked = true; true })
        assertEquals(1, s.server.requestCount)
        assertFalse(asked)
    }

    @Test
    fun aKeyWithOddCharactersIsAKeyProblemNotACrash() = runTest {
        assertEquals(AiReply.KeyRejected, s.provider.complete("gsk_a\nb", req()))
        assertEquals(AiReply.KeyRejected, s.provider.listModels("gsk_\u00e9"))
        assertEquals(0, s.server.requestCount)
    }

    @Test
    fun aCancelledCallerCancelsTheCall() = runTest {
        val slow = TestServer(timeoutMs = 10_000)
        slow.server.enqueue(mockwebserver3.MockResponse.Builder().code(200).body(slow.chatOk()).bodyDelay(5, java.util.concurrent.TimeUnit.SECONDS).build())
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch { slow.provider.complete("k", req()) }
        slow.server.takeRequest()
        job.cancelAndJoin() // returns at once; a swallowed cancellation would wait for the 5 s delay
        assertTrue(job.isCancelled)
        slow.close()
    }

    @Test
    fun aRetryAfterThatIsNotANumberFallsBackToTheResetOrSixtySeconds() = runTest {
        s.reply(429, "{}", "retry-after" to "NaN")
        assertEquals(AiReply.RateLimited(TestServer.NOW + 60_000, known = false), s.provider.complete("k", req()))
        s.reply(
            429, "{}", "x-ratelimit-remaining-requests" to "5", "x-ratelimit-remaining-tokens" to "0",
            "x-ratelimit-reset-requests" to "2m", "x-ratelimit-reset-tokens" to "9s",
        )
        assertEquals(AiReply.RateLimited(TestServer.NOW + 9_000), s.provider.complete("k", req()))
    }

    @Test
    fun theKeyIsTrimmedInTheHeader() = runTest {
        s.reply(200, s.chatOk())
        s.provider.complete("  gsk_a \n", req())
        assertEquals("Bearer gsk_a", s.server.takeRequest().headers["Authorization"])
        assertTrue(s.provider.keyPageUrl.startsWith("https://console.groq.com"))
    }

    @Test
    fun aForbiddenThatDoesNotNameTheKeyIsNotCalledARejectedKey() = runTest {
        s.reply(403, s.error("forbidden", "Access denied from your region"))
        assertEquals(AiReply.Forbidden, s.provider.complete("k", req()))
        s.reply(403, "<html>blocked</html>")
        assertEquals(AiReply.Forbidden, s.provider.listModels("k"))
    }
}
