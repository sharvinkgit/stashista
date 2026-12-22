package com.stashista.core.ai

import com.stashista.core.model.AiReply
import com.stashista.core.model.AiRequest
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import org.junit.After
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The key may sit only in the Authorization header: not in a reply, a string of any reply, the provider or an exception. */
class AiKeyNeverInErrorTest {
    private val key = "gsk_TEST-SECRET-SECRET-1234"
    private val s = TestServer(timeoutMs = 300)
    private val request = AiRequest("qwen/qwen3.8-27b", "s", "u", 100, json = true, temperature = 0.2)

    @After
    fun close() = s.close()

    private fun clean(text: String) = assertFalse(key in text, "key found in: $text")

    @Test
    fun noReplyToStringHoldsTheKeyEvenWhenTheServerEchoesIt() = runTest {
        val echo = s.error("invalid_api_key", "Invalid API Key $key")
        val replies = mutableListOf<AiReply<*>>()
        for (code in listOf(400, 401, 403, 404, 429, 500, 503, 302)) {
            s.reply(code, echo, "retry-after" to "3")
            replies += s.provider.complete(key, request)
            s.reply(code, echo)
            replies += s.provider.listModels(key)
        }
        s.reply(200, s.chatOk("echo $key"))
        replies += s.provider.complete(key, request) // a model repeating the key is the caller's text, so only errors are checked below
        replies.dropLast(1).forEach { clean(it.toString()) }
        clean(s.provider.toString())
        clean(request.toString())
    }

    @Test
    fun failuresOfTheConnectionDoNotCarryTheKey() = runTest {
        val throwing = Call.Factory { r ->
            throw IOException("failed for ${r.header("Authorization")} at ${r.url}")
        }
        val reply = OpenAiCompatibleProvider(throwing).complete(key, request)
        assertTrue(reply is AiReply.Offline)
        clean(reply.toString())

        val slow = Call.Factory { r -> throw SocketTimeoutException("timeout ${r.header("Authorization")}") }
        val timeout = OpenAiCompatibleProvider(slow).listModels(key)
        assertTrue(timeout is AiReply.ServerError)
        clean(timeout.toString())
    }

    @Test
    fun theKeyIsNeverInTheAddressOrBody() = runTest {
        s.reply(200, s.chatOk())
        s.provider.complete(key, request)
        val r = s.server.takeRequest()
        clean(r.url.toString())
        clean(r.body!!.utf8())
        assertTrue(r.headers["Authorization"] == "Bearer $key")
    }
}
