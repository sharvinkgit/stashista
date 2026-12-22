package com.stashista.app

import com.stashista.core.ai.DefaultAiJobs
import com.stashista.core.ai.OpenAiCompatibleProvider
import com.stashista.core.ai.ModelPick
import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiProvider
import com.stashista.core.model.AiReply
import com.stashista.core.model.AiRequest
import com.stashista.core.model.AiText
import com.stashista.core.model.AppSettings
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.fake.FakeAiKeyRepository
import com.stashista.core.model.fake.FakeAiStore
import com.stashista.core.model.fake.FakeSettingsRepository
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Talks to the real Groq API with the key in the environment variable GROQ_TEST_KEY; skipped (CI) without it.
 * It prints numbers only: the key is never printed, logged or stored, and no assertion message contains it.
 */
class GroqLiveTest {
    private val key: String? = System.getenv("GROQ_TEST_KEY")?.trim()?.takeIf { it.isNotEmpty() }

    /** Records tokens and the rate-limit headers of every chat call that goes through the real provider. */
    private class Recording(private val inner: AiProvider) : AiProvider by inner {
        val lines = mutableListOf<String>()
        override suspend fun complete(key: String, request: AiRequest, mayRepeat: suspend () -> Boolean): AiReply<AiText> =
            inner.complete(key, request, mayRepeat).also {
                lines += when (it) {
                    is AiReply.Ok -> "model=${request.model} tokens=${it.value.tokens} tokensLeft=${it.limits.tokensLeft} requestsLeft=${it.limits.requestsLeft}"
                    else -> "model=${request.model} reply=${it::class.simpleName}"
                }
            }
    }

    private fun links(n: Int) = (1..n).map { i ->
        val text = "Made-up page $i. " + "This page talks about topic number $i with a few plain sentences, ingredients, steps and some tips. ".repeat(8)
        AiItem(i.toLong(), "live-$i", "https://site$i.example/post-$i", "Made-up post $i", "", text, LinkCategory.WEBSITE, listOf("Websites"))
    }

    @Test
    fun liveGroq() = runBlocking {
        assumeTrue("GROQ_TEST_KEY is not set", key != null)
        val secret = key!!
        val client = PinnedAiClient.create()
        val groq = Recording(OpenAiCompatibleProvider(client))

        val models = (groq.listModels(secret) as? AiReply.Ok)?.value
        println("LIVE models=${models?.joinToString(",")}")
        assertTrue("model list not read", models != null)
        println("LIVE known present: qwen=${ModelPick.QWEN3 in models!!} oss20=${ModelPick.GPT_OSS_20B in models} oss120=${ModelPick.GPT_OSS_120B in models}")

        // Raw limits: the headers OpenAiCompatibleProvider does not expose (limit, not only what is left).
        val raw = Request.Builder().url("https://api.groq.com/openai/v1/chat/completions")
            .header("Authorization", "Bearer $secret")
            .post("""{"model":"${models.firstOrNull { ModelPick.GPT_OSS_20B == it } ?: models.first()}","messages":[{"role":"user","content":"Say ok"}],"max_completion_tokens":50}""".toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(raw).execute().use { r ->
            val names = listOf("x-ratelimit-limit-requests", "x-ratelimit-limit-tokens", "x-ratelimit-remaining-requests", "x-ratelimit-remaining-tokens", "x-ratelimit-reset-tokens")
            println("LIVE raw status=${r.code} " + names.joinToString(" ") { "$it=${r.header(it)}" })
        }

        val keys = FakeAiKeyRepository().also { it.add("groq", "live", secret) }
        val jobs = DefaultAiJobs(groq, keys, FakeAiStore(), FakeSettingsRepository(AppSettings(aiOn = true, aiDailyLimit = 100)))
        println("LIVE keyTest=" + jobs.testSecret(secret).let { it::class.simpleName })

        for (n in listOf(5, 20)) {
            groq.lines.clear()
            val batch = jobs.run(AiJob.SORT, links(n), listOf("Websites", "Websites/Recipes"))
            println("LIVE sort$n answers=${batch.answers.size} stop=${batch.stop} calls=${groq.lines}")
            Thread.sleep(60_000) // the limits are per minute: the second batch needs its own
        }

        groq.lines.clear()
        val product = AiItem(1, "live-price", "https://shop.example/blue-widget", "Blue widget", "", "Blue widget deluxe. Now only 19.99 USD, was 29.99 USD. In stock. Free shipping over 50.", LinkCategory.PRODUCT, listOf("Shopping/Products"))
        val price = jobs.run(AiJob.PRICE, listOf(product), emptyList())
        println("LIVE price answers=${price.answers.size} price=${price.answers[1L]?.price} original=${price.answers[1L]?.originalPrice} stop=${price.stop} calls=${groq.lines}")
    }
}
