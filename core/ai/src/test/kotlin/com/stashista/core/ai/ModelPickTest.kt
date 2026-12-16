package com.stashista.core.ai

import com.stashista.core.model.AiJob
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ModelPickTest {
    private val q = ModelPick.QWEN3
    private val s20 = ModelPick.GPT_OSS_20B
    private val s120 = ModelPick.GPT_OSS_120B

    @Test
    fun withoutAListTheFourKnownModelsAreUsedInJobOrder() {
        assertEquals(listOf(q, s20, s120, ModelPick.ALLAM), ModelPick.order(AiJob.SORT, emptyList()))
        assertEquals(listOf(s20, q, s120, ModelPick.ALLAM), ModelPick.order(AiJob.PRICE, emptyList()))
    }

    @Test
    fun theListDecidesWhatExistsAndUnknownChatModelsComeLastWeakOnesAtTheVeryEnd() {
        val list = listOf("zeta-chat", s120, "allam-2-7b", "whisper-large-v3", "alpha-chat", s20, "llama-guard-4")
        assertEquals(listOf(s20, s120, "alpha-chat", "zeta-chat", "allam-2-7b"), ModelPick.order(AiJob.PRICE, list))
        assertEquals(listOf(s20, s120, "alpha-chat", "zeta-chat", "allam-2-7b"), ModelPick.order(AiJob.SORT, list)) // no qwen: next family
    }

    @Test
    fun theKnownIdComesBeforeOtherVersionsOfTheSameFamily() {
        assertEquals(listOf(q, "qwen/qwen3-a"), ModelPick.order(AiJob.SORT, listOf("qwen/qwen3-a", q)).take(2))
    }

    @Test
    fun safeguardVariantsAreNotTreatedAsTheBigModel() {
        val order = ModelPick.order(AiJob.SORT, listOf("openai/gpt-oss-safeguard-20b", s120))
        assertEquals(s120, order.first())
    }

    @Test
    fun howManyModelsAreTried() {
        assertEquals(3, ModelPick.maxModels(AiJob.SORT))
        assertEquals(4, ModelPick.maxModels(AiJob.TEST))
    }

    @Test
    fun settingsPerModelAndJob() {
        assertEquals("none", ModelPick.reasoningEffort(q))
        assertEquals("low", ModelPick.reasoningEffort(s20))
        assertNull(ModelPick.reasoningEffort("allam-2-7b"))
        assertEquals(300, ModelPick.maxTokens(AiJob.SORT, q))
        assertEquals(900, ModelPick.maxTokens(AiJob.SORT, s20))
        assertEquals(20, ModelPick.maxTokens(AiJob.TEST, q))
        assertEquals(1500, ModelPick.maxTokens(AiJob.SORT, q, items = 5))
        assertEquals(2500, ModelPick.maxTokens(AiJob.SORT, q, items = 20)) // v1.2 batch ceiling
        assertEquals(4000, ModelPick.maxTokens(AiJob.SORT, s20, items = 20))
        assertEquals(0.0, ModelPick.temperature(AiJob.PRICE))
        assertEquals(0.2, ModelPick.temperature(AiJob.SORT))
        assertEquals(false, ModelPick.jsonMode(AiJob.TEST))
        assertEquals(true, ModelPick.jsonMode(AiJob.PRICE))
    }
}
