package com.stashista.core.ai

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** A fake Groq on localhost. The real GuardedHttp refuses localhost, so tests use a plain client. */
class TestServer(timeoutMs: Long = 5_000) {
    val server = MockWebServer().also { it.start() }
    val client = OkHttpClient.Builder().readTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
    val provider = OpenAiCompatibleProvider(client, baseUrl = server.url("/openai/v1").toString().trimEnd('/'), now = { NOW })

    fun reply(code: Int, body: String = "{}", vararg headers: Pair<String, String>) {
        server.enqueue(MockResponse.Builder().code(code).body(body).also { b -> headers.forEach { b.setHeader(it.first, it.second) } }.build())
    }

    fun chatOk(text: String = "{\"a\":1}", tokens: Int = 42) =
        """{"choices":[{"message":{"content":${org.json.JSONObject.quote(text)}}}],"usage":{"total_tokens":$tokens}}"""

    fun error(code: String, message: String = "x", param: String? = null) =
        """{"error":{"message":"$message","code":"$code"${param?.let { ""","param":"$it"""" } ?: ""}}}"""

    fun close() = server.close()

    companion object { const val NOW = 1_000_000L }
}
