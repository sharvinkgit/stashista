package com.stashista.core.ai

import com.stashista.core.model.AiLimits
import com.stashista.core.model.AiProvider
import com.stashista.core.model.AiReply
import com.stashista.core.model.AiRequest
import com.stashista.core.model.AiText
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.util.Locale
import kotlin.coroutines.resume

/**
 * One company of [AiService] through its OpenAI-compatible API. Every problem comes back as an [AiReply], never as an exception,
 * and the key is only ever put in a header: it is not stored, logged or part of any reply or address.
 *
 * Gemini alone uses Google's own `generateContent`: JSON answers and the key header are documented there, while Google's
 * OpenAI-compatible address refused its newer keys (docs/AI_PROVIDERS.md).
 *
 * [client] must be the pinned AI client: https to the hosts of [AiService] on 443 only, redirects off, no cookies or cache,
 * timeouts set. [baseUrl] is another host only in tests. A 400 that blames a parameter this class sent (JSON mode, reasoning) is repeated
 * once without it, if `mayRepeat` agrees, so one [complete] can send two requests.
 */
class OpenAiCompatibleProvider(
    private val client: Call.Factory,
    private val service: AiService = AiService.GROQ,
    private val baseUrl: String = service.baseUrl(),
    private val now: () -> Long = System::currentTimeMillis,
) : AiProvider {

    /** The address is that of the key's own company, so the key can go nowhere else. */
    constructor(client: Call.Factory, key: CompanyKey) : this(client, key.service, key.service.baseUrl(key.account))

    override val id = service.id
    override val keyPageUrl = service.keyPageUrl

    // Models that refused an added parameter in this run; they are not asked again.
    private val noReasoning = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val noJsonMode = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    override fun toString() = "OpenAiCompatibleProvider(${service.id})"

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

    override suspend fun complete(key: String, request: AiRequest, mayRepeat: suspend () -> Boolean): AiReply<AiText> {
        if (service == AiService.GEMINI) return gemini(key, request)
        val first = chat(key, request)
        val dropReasoning = first.sentReasoning && "reasoning" in first.blame
        val dropJson = first.sentJson && JSON_TERMS.any { it in first.blame }
        if (!dropReasoning && !dropJson) return first.reply
        if (!mayRepeat()) return first.reply
        if (dropReasoning) noReasoning += request.model
        if (dropJson) noJsonMode += request.model
        return chat(key, request).reply
    }

    private class Step(val reply: AiReply<AiText>, val blame: String, val sentJson: Boolean, val sentReasoning: Boolean)

    private suspend fun chat(key: String, r: AiRequest): Step {
        val sendJson = r.json && r.model !in noJsonMode
        val effort = if (r.model in noReasoning) null else ModelPick.reasoningEffort(r.model)
        val body = JSONObject()
            .put("model", r.model)
            .put("messages", JSONArray().put(msg("system", r.system)).put(msg("user", r.user)))
            .put("temperature", r.temperature)
            .put(service.maxTokensField, r.maxTokens)
        val extra = JSONObject(service.extraBody)
        extra.keys().forEach { body.put(it, extra.get(it)) }
        if (sendJson) body.put("response_format", JSONObject().put("type", "json_object"))
        if (effort != null) body.put("reasoning_effort", effort)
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
        return Step(reply, blame, sendJson, effort != null)
    }

    /** No temperature (Google ignores it) and no thinking level (this model hardly thinks unless told to). */
    private suspend fun gemini(key: String, r: AiRequest): AiReply<AiText> {
        fun content(text: String) = JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))
        val config = JSONObject().put("maxOutputTokens", r.maxTokens)
        if (r.json) config.put("responseMimeType", "application/json")
        val body = JSONObject().put("systemInstruction", content(r.system))
            .put("contents", JSONArray().put(content(r.user).put("role", "user"))).put("generationConfig", config)
        return send(key, Request.Builder().url("$baseUrl/models/${r.model}:generateContent").post(body.toString().toRequestBody(JSON))) { root, _ ->
            val parts = root.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return@send null
            val text = (0 until parts.length()).mapNotNull { parts.optJSONObject(it) }.filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }
            if (text.isBlank()) null else AiText(text, root.optJSONObject("usageMetadata")?.optInt("totalTokenCount") ?: 0)
        }
    }

    /** One request; maps every outcome to a reply. [read] returns null when the answer is not usable. */
    private suspend fun <T> send(
        key: String,
        builder: Request.Builder,
        onBadRequest: (String) -> Unit = {},
        read: (JSONObject, Response) -> T?,
    ): AiReply<T> {
        return try {
            // A key with a control or non-ASCII character makes OkHttp refuse the header: that is a bad key.
            val request = builder
                .apply { if (service == AiService.GEMINI) header("x-goog-api-key", key.trim()) else header("Authorization", "Bearer ${key.trim()}") }
                .header("Accept", "application/json")
                .header("User-Agent", "Stashista")
                .build()
            call(request) { response -> map(response, onBadRequest, read) }
        } catch (e: IllegalArgumentException) {
            AiReply.KeyRejected
        } catch (e: IOException) {
            failed(e)
        }
    }

    private fun failed(e: IOException): AiReply<Nothing> =
        if (e is InterruptedIOException) AiReply.ServerError else AiReply.Offline // slow provider: retried once, then another model

    /** Like GuardedHttp's await: a cancelled caller cancels the call. */
    private suspend fun <T> call(request: Request, read: (Response) -> AiReply<T>): AiReply<T> =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = cont.resume(failed(e))
                override fun onResponse(call: Call, response: Response) {
                    cont.resume(
                        try {
                            response.use(read)
                        } catch (e: IOException) {
                            failed(e)
                        },
                    )
                }
            })
        }

    private fun <T> map(response: Response, onBadRequest: (String) -> Unit, read: (JSONObject, Response) -> T?): AiReply<T> {
        val text = response.peekBody(MAX_BODY).string() // an answer is never read past 256 KiB (SECURITY_PLAN 9.3)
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
        } || error.message.startsWith("no such model") || (error.message.contains("model") && listOf("decommission", "not found", "does not exist", "no longer supported", "do not have access").any { it in error.message })
        return when {
            code == 429 || code == 402 -> rateLimited(response, error) // 402: no free use left on this account
            code == 401 -> AiReply.KeyRejected
            code == 404 || code == 410 || ((code == 403 || code == 400) && modelProblem) -> AiReply.ModelUnavailable
            code == 403 && ("invalid_api_key" in error.code || "api key" in error.message) -> AiReply.KeyRejected
            code == 400 && error.message.startsWith("api key") -> AiReply.KeyRejected // Google: "API key not valid", "API key expired"
            code == 403 || (code == 400 && error.status == "failed_precondition") -> AiReply.Forbidden // 400: Google's word for region or account
            code == 408 || code in 500..599 -> AiReply.ServerError
            code == 400 -> {
                onBadRequest((error.param + " " + error.message).lowercase(Locale.ROOT))
                AiReply.BadAnswer
            }
            else -> AiReply.BadAnswer
        }
    }

    private class ApiError(val code: String, val message: String, val param: String, val status: String)

    private fun errorOf(body: String): ApiError = try {
        val root = JSONObject(body)
        val e = root.optJSONObject("error") ?: root.optJSONArray("errors")?.optJSONObject(0) // the second form is Cloudflare's
        fun field(name: String) = e?.optString(name).orEmpty().takeIf { it != "null" }.orEmpty().lowercase(Locale.ROOT)
        ApiError(field("code"), field("message"), field("param"), field("status"))
    } catch (e: JSONException) {
        ApiError("", "", "", "")
    }

    /** The reset of the limit that is used up, else the sooner one. */
    private fun resetSeconds(r: Response): Double? {
        val resetRequests = seconds(r.header("x-ratelimit-reset-requests"))
        val resetTokens = seconds(r.header("x-ratelimit-reset-tokens"))
        return when {
            r.header("x-ratelimit-remaining-requests")?.toIntOrNull() == 0 -> resetRequests
            r.header("x-ratelimit-remaining-tokens")?.toIntOrNull() == 0 -> resetTokens
            else -> listOfNotNull(resetRequests, resetTokens).minOrNull()
        }
    }

    private fun limits(r: Response) = AiLimits(
        r.header("x-ratelimit-remaining-requests")?.toIntOrNull(),
        r.header("x-ratelimit-remaining-tokens")?.toIntOrNull(),
        resetSeconds(r)?.let { now() + (it * 1000).toLong() },
    )

    /**
     * `retry-after` seconds, else the limit's reset time, else 60 s and not `known`; never less than 1 s or more than a day.
     * Cloudflare sends no time when the free day is used up (code 3036): its day ends at 00:00 UTC.
     */
    private fun rateLimited(r: Response, error: ApiError): AiReply.RateLimited {
        val s = r.header("retry-after")?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }
            ?: resetSeconds(r)
            ?: r.header("x-ratelimit-reset")?.trim()?.toLongOrNull()?.let { (it - now()) / 1000.0 }?.takeIf { it > 0 } // OpenRouter: epoch ms
            ?: ((DAY_MS - now() % DAY_MS) / 1000.0).takeIf { error.code == "3036" }
        return AiReply.RateLimited(now() + ((s ?: 60.0).coerceIn(1.0, 86_400.0) * 1000).toLong(), known = s != null)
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
        private const val DAY_MS = 86_400_000L
        private const val MAX_BODY = 256L * 1024
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private val JSON_TERMS = listOf("response_format", "json output", "json mode", "json_object")
        private val DURATION = Regex("""(\d+(?:\.\d+)?)(ms|h|m|s)""")
    }
}
