package com.stashista.app

import android.app.Application
import com.stashista.core.ai.ModelPick
import com.stashista.core.model.AiLimits
import com.stashista.core.model.AiProvider
import com.stashista.core.model.AiReply
import com.stashista.core.model.AiRequest
import com.stashista.core.model.AiText
import com.stashista.core.model.fake.FakeSecretStore
import com.stashista.core.model.fake.fakeLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** PARITY J08, J09: the container's own organizer uses AI (it was built without it once). Real container, counting provider. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AiOrganizerWiredTest {
    private val calls = CopyOnWriteArrayList<AiRequest>()
    private val provider = object : AiProvider {
        override val id = "groq"
        override val keyPageUrl = "https://example.invalid"
        override suspend fun listModels(key: String): AiReply<List<String>> = AiReply.Ok(listOf(ModelPick.QWEN3), AiLimits())
        override suspend fun complete(key: String, request: AiRequest, mayRepeat: suspend () -> Boolean): AiReply<AiText> {
            calls += request
            val numbers = Regex(""""n":(\d+)""").findAll(request.user).map { it.groupValues[1] }
            return AiReply.Ok(AiText("""{"results":[${numbers.joinToString(",") { """{"n":$it,"title":"T$it"}""" }}]}""", 10), AiLimits())
        }
    }

    @Test
    fun sendToAiOnTheContainersOrganizerMakesAProviderCall() = runBlocking(Dispatchers.Default) {
        val c = AppContainer(RuntimeEnvironment.getApplication(), provider, FakeSecretStore())
        withTimeout(20_000) {
            c.services.settings.settings.first { it != null }
            c.services.settings.update { it.copy(aiOn = true) }
            val added = c.services.aiKeys.add("groq", "Main", "gsk_wired_test_1234")
            assertTrue("key added: $added", added is com.stashista.core.model.Outcome.Ok)
            c.services.ai.ready.first { it }
            val id = c.services.links.save(fakeLink("https://wired.example/a", "Wired")).id
            assertTrue(c.services.organizer.sendToAi(listOf(id)))
            while (calls.isEmpty()) delay(50)
        }
        assertTrue(calls.size >= 1)
    }
}
