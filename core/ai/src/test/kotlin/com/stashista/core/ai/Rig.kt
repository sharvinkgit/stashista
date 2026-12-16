package com.stashista.core.ai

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
import com.stashista.core.model.fake.FakeSettingsRepository
import kotlinx.coroutines.runBlocking

const val NOW = 1_700_000_000_000L
const val DAY = "2026-12-16"
val Q = ModelPick.QWEN3
val S20 = ModelPick.GPT_OSS_20B
val S120 = ModelPick.GPT_OSS_120B

/** A scripted provider: [script] decides the reply of call number n (0-based). It records every call. */
class FakeProvider(var script: (call: Int, key: String, request: AiRequest) -> AiReply<AiText>) : AiProvider {
    override val id = "groq"
    override val keyPageUrl = "https://example.invalid/keys"
    class Call(val key: String, val request: AiRequest)
    val calls = mutableListOf<Call>()
    var listCalls = 0

    override suspend fun listModels(key: String): AiReply<List<String>> {
        listCalls++
        return AiReply.Ok(listOf(Q, S20, S120), AiLimits())
    }

    override suspend fun complete(key: String, request: AiRequest, mayRepeat: suspend () -> Boolean): AiReply<AiText> {
        calls += Call(key, request)
        return script(calls.size - 1, key, request)
    }
}

fun ok(json: String, tokens: Int = 10): AiReply<AiText> = AiReply.Ok(AiText(json, tokens), AiLimits())

/** `results` answer for the given per-number objects. */
fun results(vararg objects: String) = """{"results":[${objects.joinToString(",")}]}"""

fun item(
    id: Long,
    title: String = "Title $id",
    text: String = "page text $id",
    url: String = "https://example.com/p/$id",
    category: LinkCategory = LinkCategory.WEBSITE,
    folders: List<String> = emptyList(),
    isReel: Boolean = false,
    shop: Boolean = false,
    creator: Boolean = false,
    description: String = "",
) = AiItem(id, "key-$id", url, title, description, text, category, folders, isReel, shop, creator)

class Rig(
    settings: AppSettings = AppSettings(aiOn = true, aiDailyLimit = 100),
    secrets: List<String> = listOf("gsk_one", "gsk_two"),
    withModelList: Boolean = true,
    script: (Int, String, AiRequest) -> AiReply<AiText> = ::answerEveryItem,
) {
    val provider = FakeProvider(script)
    val keys = FakeAiKeyRepository()
    val store = FakeAiStore { NOW }
    val settingsRepo = FakeSettingsRepository(settings)
    val pauses = mutableListOf<Long>()
    val jobs = DefaultAiJobs(provider, keys, store, settingsRepo, now = { NOW }, today = { DAY }, pause = { pauses += it })

    init {
        runBlocking {
            secrets.forEachIndexed { i, s -> keys.add("groq", "key $i", s) }
            if (withModelList) store.putModels("groq", ModelList(listOf(Q, S20, S120), NOW))
        }
    }

    suspend fun run(items: List<AiItem>, folders: List<String> = emptyList(), job: AiJob = AiJob.SORT, fresh: Boolean = false) =
        jobs.run(job, items, folders, fresh)
}

/** The default answer: a title for every item number found in the request. */
fun answerEveryItem(call: Int, key: String, request: AiRequest): AiReply<AiText> {
    val numbers = Regex(""""n":(\d+)""").findAll(request.user).map { it.groupValues[1] }.toList()
    return ok(results(*numbers.map { """{"n":$it,"title":"Title $it"}""" }.toTypedArray()))
}
