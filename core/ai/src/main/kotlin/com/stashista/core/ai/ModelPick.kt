package com.stashista.core.ai

import com.stashista.core.model.AiJob
import com.stashista.core.model.ModelList
import java.util.Locale

/** Which Groq models to try for a job, and the request settings that go with each model (PARITY J10, J11, J12). */
object ModelPick {
    const val QWEN3 = "qwen/qwen3.8-27b"
    const val GPT_OSS_20B = "openai/gpt-oss-20b"
    const val GPT_OSS_120B = "openai/gpt-oss-120b"
    const val ALLAM = "allam-2-7b" // 4k context: only for tiny jobs, always tried last

    const val MAX_MODELS_PER_CALL = 3
    const val MAX_MODELS_KEY_TEST = 4

    const val LIST_MAX_AGE_MS = 24L * 60 * 60 * 1000
    const val LIST_RETRY_MS = 10L * 60 * 1000

    private val NON_CHAT = listOf(
        "whisper", "orpheus", "tts", "playai", "guard", "embed", "speech", "transcri", "distil-", "rerank", "moderation",
    )

    private enum class Family(val default: String, val matches: (String) -> Boolean) {
        QWEN3(ModelPick.QWEN3, { "qwen3" in it }),
        OSS_20B(GPT_OSS_20B, { "gpt-oss-20b" in it && "safeguard" !in it }),
        OSS_120B(GPT_OSS_120B, { "gpt-oss-120b" in it && "safeguard" !in it }),
    }

    private fun families(job: AiJob) = when (job) {
        AiJob.SORT, AiJob.TEST -> listOf(Family.QWEN3, Family.OSS_20B, Family.OSS_120B)
        AiJob.PRICE -> listOf(Family.OSS_20B, Family.QWEN3, Family.OSS_120B)
    }

    /** Models tried for one call: 4 for the key test, else 3. */
    fun maxModels(job: AiJob): Int = if (job == AiJob.TEST) MAX_MODELS_KEY_TEST else MAX_MODELS_PER_CALL

    fun isChatModel(id: String): Boolean {
        val lower = id.trim().lowercase(Locale.ROOT)
        return lower.isNotEmpty() && NON_CHAT.none { it in lower }
    }

    /**
     * The job's preferred families first (the known id before other versions), then unknown chat models A to Z,
     * weak ones last. An empty list gives the four known models.
     */
    fun order(job: AiJob, available: List<String>): List<String> {
        val families = families(job)
        val chat = available.map { it.trim() }.filter(::isChatModel).distinct()
        if (chat.isEmpty()) return families.map { it.default } + ALLAM
        val ordered = LinkedHashSet<String>()
        for (family in families) {
            chat.filter { family.matches(it.lowercase(Locale.ROOT)) }
                .sortedWith(compareBy({ it != family.default }, { it }))
                .let(ordered::addAll)
        }
        val (weak, normal) = chat.filter { it !in ordered }.partition { "allam" in it.lowercase(Locale.ROOT) }
        ordered.addAll(normal.sorted())
        ordered.addAll(weak.sorted())
        return ordered.toList()
    }

    /** Per link, times [items], never above the v1.2 batch ceiling (2500, or 4000 for models which also think). */
    fun maxTokens(job: AiJob, model: String, items: Int = 1): Int {
        val reasoning = model.lowercase(Locale.ROOT).let { "gpt-oss" in it || "glm-5" in it || "gemini" in it }
        val each = when (job) {
            AiJob.SORT -> if (reasoning) 900 else 300
            AiJob.PRICE -> if (reasoning) 800 else 160
            AiJob.TEST -> return if (reasoning) 200 else 20
        }
        return (each * items.coerceAtLeast(1)).coerceAtMost(if (reasoning) 4000 else 2500)
    }

    fun temperature(job: AiJob): Double = if (job == AiJob.PRICE) 0.0 else 0.2

    /** The test reply is plain text; the other jobs ask for a JSON object. */
    fun jsonMode(job: AiJob): Boolean = job != AiJob.TEST

    /** qwen3 gets no reasoning, gpt-oss low reasoning. */
    fun reasoningEffort(model: String): String? {
        val lower = model.lowercase(Locale.ROOT)
        return when {
            "qwen3" in lower -> "none"
            "gpt-oss" in lower -> "low"
            else -> null
        }
    }

    /** True when the saved list is missing or older than 24 h and the last try was over 10 minutes ago. */
    fun listDue(cached: ModelList?, lastTryAt: Long?, now: Long): Boolean {
        val stale = cached == null || cached.models.isEmpty() || now - cached.checkedAt > LIST_MAX_AGE_MS
        return stale && (lastTryAt == null || now - lastTryAt >= LIST_RETRY_MS)
    }
}
