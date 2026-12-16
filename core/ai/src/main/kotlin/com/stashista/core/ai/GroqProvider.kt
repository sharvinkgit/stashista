package com.stashista.core.ai

import com.stashista.core.model.AiLimits
import com.stashista.core.model.AiProvider
import com.stashista.core.model.AiReply
import com.stashista.core.model.AiRequest
import com.stashista.core.model.AiText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Locale

/**
 * Groq through the OpenAI-compatible API. Every problem comes back as an [AiReply], never as an exception, and the key is
 * only ever put in the Authorization header: it is not stored, logged or part of any reply.
 *
 * [client] must be a guarded one (no private addresses, no redirects, short timeouts); [baseUrl] only changes in tests.
 * A 400 that blames a parameter this class added (JSON mode, reasoning) is repeated once without it, so one
 * [complete] can send two requests.
 */
class GroqProvider(
    private val client: Call.Factory,
    private val baseUrl: String = BASE_URL,
    private val now: () -> Long = System::currentTimeMillis,
) : AiProvider {

    override val id = "groq"
    override val keyPageUrl = "https://console.groq.com/keys"

    // Models that refused an added parameter in this run; they are not asked again.
    private val noReasoning = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val noJsonMode = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    override fun toString() = "GroqProvider"

    override suspend fun listModels(key: String): AiReply<List<String>> =
        send(key, Request.Builder().url("$baseUrl/models").get()) { root, _ ->
            val data = root.optJSONArray("data") ?: return@send null
            (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                .filter { it.optBoolean("active", true) && it.has("id") }
                .filter { it.hasText("input_modalities") && it.hasText("output_modalities") }
                .map { it.optString("id").trim() }
                .filter(ModelPick::isChatModel)
                .distinct().sorted()
        }.let { if (it is AiReply.Ok && it.value.isEmpty()) AiReply.BadAnswer else it }

    override suspend fun complete(key: String, request: AiRequest): AiReply<AiText> {
        val first = chat(key, request)
        if (first !is Rejected) return first.reply
        val blame = first.blame
        val dropReasoning = ModelPick.reasoningEffort(request.model) != null && "reasoning" in blame
        val dropJson = request.json && ("response_format" in blame || "json" in blame)
        if (!dropReasoning && !dropJson) return first.reply
        if (dropReasoning) noReasoning += request.model
        if (dropJson) noJsonMode += request.model
        return chat(key, request).reply
    }

    private sealed interface Step {
        val reply: AiReply<AiText>
    }
    private class Done(override val reply: AiReply<AiText>) : Step
    private class Rejected(override val reply: AiReply<AiText>, val blame: String) : Step

    private suspend fun chat(key: String, r: AiRequest): Step {
        val body = JSONObject()
            .put("model", r.model)
            .put("messages", JSONArray().put(msg("system", r.system)).put(msg("user", r.user)))
            .put("temperature", r.temperature)
            .put("max_completion_tokens", r.maxTokens)
        if (r.json && r.model !in noJsonMode) body.put("response_format", JSONObject().put("type", "json_object"))
        if (r.model !in noReasoning) ModelPick.reasoningEffort(r.model)?.let { body.put("reasoning_effort", it) }
        var blame = ""
        val reply = send(
            key,
            Request.Builder().url("$baseUrl/chat/completions").post(body.toString().toRequestBody(JSON)),
            onBadRequest = { blame = it },
        ) { root, _ ->
            val message = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message") ?: return@send null
            val text = if (message.isNull("content")) "" else message.optString("content")
            if (text.isBlank()) null else AiText(text, root.optJSONObject("usage")?.optInt("total_tokens") ?: 0)
        }
        return if (blame.isNotEmpty()) Rejected(reply, blame) else Done(reply)
    }

    /** One request; maps every outcome to a reply. [read] returns null when the answer is not usable. */
    private suspend fun <T> send(
        key: String,
        builder: Request.Builder,
        onBadRequest: (String) -> Unit = {},
        read: (JSONObject, Response) -> T?,
    ): AiReply<T> {
        val request = builder
            .header("Authorization", "Bearer ${key.trim()}")
            .header("Accept", "application/json")
            .header("User-Agent", "Stashista")
            .build()
        return try {
            runInterruptible(Dispatchers.IO) {
                client.newCall(request).execute().use { response -> map(response, onBadRequest, read) }
            }
        } catch (e: SocketTimeoutException) {
            AiReply.ServerError // slow provider: the caller retries once, then tries another model
        } catch (e: IOException) {
            AiReply.Offline
        }
    }

    private fun <T> map(response: Response, onBadRequest: (String) -> Unit, read: (JSONObject, Response) -> T?): AiReply<T> {
        val text = response.peekBody(MAX_BODY).string() // an answer is never read past 1 MiB
        val code = response.code
        if (response.isSuccessful) {
            val value = try {
                read(JSONObject(text), response)
            } catch (e: JSONException) {
                null
            } ?: return AiReply.BadAnswer
            return AiReply.Ok(value, limits(response))
        }
        val error = errorOf(text)
        val modelProblem = error.code.let { c ->
            listOf("model_not_found", "decommission", "model_permission", "model_not_active", "model_terms").any { it in c }
        } || (error.message.contains("model") && listOf("decommission", "not found", "does not exist", "no longer supported", "do not have access").any { it in error.message })
        return when {
            code == 429 -> AiReply.RateLimited(retryAt(response))
            code == 401 -> AiReply.KeyRejected
            code == 404 || ((code == 403 || code == 400) && modelProblem) -> AiReply.ModelUnavailable
            code == 403 -> AiReply.KeyRejected
            code in 500..599 -> AiReply.ServerError
            code == 400 -> {
                onBadRequest((error.param + " " + error.message).lowercase(Locale.ROOT))
                AiReply.BadAnswer
            }
            else -> AiReply.BadAnswer
        }
    }

    private class ApiError(val code: String, val message: String, val param: String)

    private fun errorOf(body: String): ApiError = try {
        val e = JSONObject(body).optJSONObject("error")
        fun field(name: String) = e?.optString(name).orEmpty().takeIf { it != "null" }.orEmpty().lowercase(Locale.ROOT)
        ApiError(field("code"), field("message"), field("param"))
    } catch (e: JSONException) {
        ApiError("", "", "")
    }

    private fun limits(r: Response): AiLimits {
        val requests = r.header("x-ratelimit-remaining-requests")?.toIntOrNull()
        val tokens = r.header("x-ratelimit-remaining-tokens")?.toIntOrNull()
        val resetRequests = seconds(r.header("x-ratelimit-reset-requests"))
        val resetTokens = seconds(r.header("x-ratelimit-reset-tokens"))
        // The reset that matters is the one of the limit that is used up, else the sooner one.
        val reset = when {
            requests == 0 -> resetRequests
            tokens == 0 -> resetTokens
            else -> listOfNotNull(resetRequests, resetTokens).minOrNull()
        }
        return AiLimits(requests, tokens, reset?.let { now() + (it * 1000).toLong() })
    }

    /** `retry-after` seconds, else the header reset times, else 60 s; never less than 1 s or more than a day. */
    private fun retryAt(r: Response): Long {
        val s = r.header("retry-after")?.trim()?.toDoubleOrNull()
            ?: listOfNotNull(seconds(r.header("x-ratelimit-reset-requests")), seconds(r.header("x-ratelimit-reset-tokens"))).maxOrNull()
            ?: 60.0
        return now() + (s.coerceIn(1.0, 86_400.0) * 1000).toLong()
    }

    /** "1m26.4s", "7.66s", "250ms", "2h3m" to seconds. */
    private fun seconds(text: String?): Double? {
        if (text.isNullOrBlank()) return null
        val parts = DURATION.findAll(text.trim()).toList()
        if (parts.isEmpty() || parts.sumOf { it.value.length } != text.trim().length) return null
        return parts.sumOf {
            val n = it.groupValues[1].toDouble()
            when (it.groupValues[2]) { "h" -> n * 3600; "m" -> n * 60; "ms" -> n / 1000; else -> n }
        }
    }

    private fun msg(role: String, content: String) = JSONObject().put("role", role).put("content", content)

    private fun JSONObject.hasText(name: String): Boolean {
        val a = optJSONArray(name) ?: return true // the list may not say; then it is a chat model
        return (0 until a.length()).any { a.optString(it) == "text" }
    }

    companion object {
        const val BASE_URL = "https://api.groq.com/openai/v1"
        private const val MAX_BODY = 1L shl 20
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private val DURATION = Regex("""(\d+(?:\.\d+)?)(ms|h|m|s)""")
    }
}
