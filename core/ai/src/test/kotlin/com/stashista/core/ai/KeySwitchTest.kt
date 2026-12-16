package com.stashista.core.ai

import com.stashista.core.model.AiJob
import com.stashista.core.model.AiReply
import com.stashista.core.model.AiStop
import com.stashista.core.model.AppSettings
import com.stashista.core.model.KeyState
import com.stashista.core.model.KeyTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class KeySwitchTest {
    private val good = results("""{"n":1,"title":"Good page"}""")

    @Test
    fun aRateLimitedKeyRestsForThatModelOnlyAndTheNextKeyAnswers() = runTest {
        val rig = Rig { call, _, _ -> if (call == 0) AiReply.RateLimited(NOW + 30_000) else ok(good) }
        val batch = rig.run(listOf(item(1)))
        assertEquals(listOf("gsk_one", "gsk_two"), rig.provider.calls.map { it.key })
        assertEquals("Good page", batch.answers[1]?.title)
        assertEquals(null, batch.stop)
        val first = rig.keys.observeAll().first().first()
        assertTrue(rig.keys.usable("groq", Q, NOW).none { it == first.id })
        assertTrue(rig.keys.usable("groq", S20, NOW).any { it == first.id }) // other models are still open
    }

    @Test
    fun aRejectedKeyIsMarkedNotWorkingAndNotAskedAgain() = runTest {
        val rig = Rig { call, _, _ -> if (call == 0) AiReply.KeyRejected else ok(good) }
        assertEquals("Good page", rig.run(listOf(item(1))).answers[1]?.title)
        assertEquals(KeyState.NOT_WORKING, rig.keys.observeAll().first().first().state)
        rig.run(listOf(item(2)), fresh = true)
        assertEquals(listOf("gsk_one", "gsk_two", "gsk_two"), rig.provider.calls.map { it.key })
    }

    @Test
    fun whenEveryKeyRestsForAModelTheNextModelIsTried() = runTest {
        val rig = Rig { _, _, req -> if (req.model == Q) AiReply.RateLimited(NOW + 5_000) else ok(good) }
        val batch = rig.run(listOf(item(1)))
        assertEquals(listOf(Q, Q, S20), rig.provider.calls.map { it.request.model })
        assertEquals("Good page", batch.answers[1]?.title)
    }

    @Test
    fun nothingLeftGivesRestingUntilTheEarliestTimeAndNoAnswer() = runTest {
        val rig = Rig { call, _, _ -> AiReply.RateLimited(NOW + 1_000L * (call + 1)) }
        val batch = rig.run(listOf(item(1)))
        assertEquals(AiStop.Resting(NOW + 1_000), batch.stop)
        assertTrue(batch.answers.isEmpty())
        assertEquals(6, rig.provider.calls.size) // 3 models, 2 keys
    }

    @Test
    fun allKeysRejectedGivesNoKey() = runTest {
        val rig = Rig { _, _, _ -> AiReply.KeyRejected }
        assertEquals(AiStop.NoKey, rig.run(listOf(item(1))).stop)
        assertEquals(2, rig.provider.calls.size)
    }

    @Test
    fun aModelThatIsNotAvailableMovesOnToTheNextModelWithTheSameKey() = runTest {
        val rig = Rig(secrets = listOf("gsk_one")) { _, _, req -> if (req.model == Q) AiReply.ModelUnavailable else ok(good) }
        rig.run(listOf(item(1)))
        assertEquals(listOf(Q, S20), rig.provider.calls.map { it.request.model })
    }

    @Test
    fun aServerErrorIsRetriedOnceAfterTwoSecondsThenTheNextModelIsTried() = runTest {
        val rig = Rig(secrets = listOf("gsk_one")) { call, _, _ -> if (call < 2) AiReply.ServerError else ok(good) }
        val batch = rig.run(listOf(item(1)))
        assertEquals(listOf(2_000L), rig.pauses)
        assertEquals(listOf(Q, Q, S20), rig.provider.calls.map { it.request.model })
        assertEquals("Good page", batch.answers[1]?.title)
    }

    @Test
    fun aProviderThatKeepsFailingGivesProviderProblem() = runTest {
        val rig = Rig(secrets = listOf("gsk_one")) { _, _, _ -> AiReply.ServerError }
        assertEquals(AiStop.ProviderProblem, rig.run(listOf(item(1))).stop)
        assertEquals(6, rig.provider.calls.size) // 3 models, each twice
    }

    @Test
    fun noConnectionStopsAtOnce() = runTest {
        val rig = Rig { _, _, _ -> AiReply.Offline }
        assertEquals(AiStop.Offline, rig.run(listOf(item(1))).stop)
        assertEquals(1, rig.provider.calls.size)
    }

    @Test
    fun anAnswerNobodyCanUseTriesAnotherModelAndEndsWithoutAStop() = runTest {
        val rig = Rig(secrets = listOf("gsk_one")) { _, _, _ -> ok("sorry, I cannot") }
        val batch = rig.run(listOf(item(1)))
        assertEquals(3, rig.provider.calls.size)
        assertEquals(null, batch.stop) // the caller counts this as an attempt
        assertTrue(batch.answers.isEmpty())
    }

    @Test
    fun theDailyLimitIsCountedBeforeEverySendAndStopsTheRest() = runTest {
        val rig = Rig(AppSettings(aiOn = true, aiDailyLimit = 1)) { _, _, _ -> AiReply.RateLimited(NOW + 1_000) }
        assertEquals(AiStop.DailyLimit, rig.run(listOf(item(1))).stop)
        assertEquals(1, rig.provider.calls.size)
        assertEquals(1, rig.store.observeRequests(DAY).first())
    }

    @Test
    fun theRepeatOfAFixedRequestIsCountedThroughMayRepeat() = runTest {
        val rig = Rig(AppSettings(aiOn = true, aiDailyLimit = 1), secrets = listOf("gsk_one"))
        var allowed: Boolean? = null
        rig.provider.script = { _, _, _ -> ok(good) }
        val counting = object : com.stashista.core.model.AiProvider by rig.provider {
            override suspend fun complete(key: String, request: com.stashista.core.model.AiRequest, mayRepeat: suspend () -> Boolean) =
                rig.provider.complete(key, request, mayRepeat).also { allowed = mayRepeat() } // the provider would ask this before a repeat
        }
        val jobs = DefaultAiJobs(counting, rig.keys, rig.store, rig.settingsRepo, now = { NOW }, today = { DAY }, pause = {})
        jobs.run(AiJob.SORT, listOf(item(1)), emptyList(), false)
        assertEquals(false, allowed) // limit 1 was used by the send itself
        assertEquals(1, rig.store.observeRequests(DAY).first())
    }

    @Test
    fun theSwitchAndTheKeysAreCheckedFirst() = runTest {
        val off = Rig(AppSettings(aiOn = false))
        assertEquals(AiStop.SwitchedOff, off.run(listOf(item(1))).stop)
        val none = Rig(secrets = emptyList())
        assertEquals(AiStop.NoKey, none.run(listOf(item(1))).stop)
        assertEquals(0, off.provider.calls.size + none.provider.calls.size)
        assertEquals(false, off.jobs.ready.first())
        assertEquals(false, none.jobs.ready.first())
        assertEquals(true, Rig().jobs.ready.first())
    }

    @Test
    fun atMostThreeModelsAndTheUsersChoiceComesFirst() = runTest {
        val rig = Rig(AppSettings(aiOn = true, aiModels = mapOf(AiJob.SORT to S120))) { _, _, _ -> AiReply.ModelUnavailable }
        rig.run(listOf(item(1)))
        assertEquals(listOf(S120, Q, S20), rig.provider.calls.map { it.request.model }.distinct())
    }

    @Test
    fun theModelListIsReadWhenMissingAndTokensAreCounted() = runTest {
        val rig = Rig(withModelList = false) { _, _, _ -> ok(good, tokens = 77) }
        rig.run(listOf(item(1)))
        assertEquals(1, rig.provider.listCalls)
        assertEquals(listOf(Q, S20, S120), rig.store.models("groq")?.models)
    }

    @Test
    fun theKeyTestSaysWhichModelAnsweredOrWhyNot() = runTest {
        val rig = Rig(secrets = listOf("gsk_one")) { _, _, req -> if (req.model == Q) AiReply.ModelUnavailable else ok("OK\n") }
        val id = rig.keys.observeAll().first().first().id
        assertEquals(KeyTest.Works(S20, "OK", Q), rig.jobs.testKey(id))
        rig.provider.script = { _, _, _ -> AiReply.KeyRejected }
        assertEquals(KeyTest.Failed(null), rig.jobs.testKey(id))
        assertEquals(KeyState.NOT_WORKING, rig.keys.observeAll().first().first().state)
    }

    @Test
    fun aRateLimitInTheKeyTestIsReportedAsResting() = runTest {
        val rig = Rig(secrets = listOf("gsk_one")) { _, _, _ -> AiReply.RateLimited(NOW + 9_000) }
        val id = rig.keys.observeAll().first().first().id
        assertEquals(KeyTest.Failed(AiStop.Resting(NOW + 9_000)), rig.jobs.testKey(id))
    }

    @Test
    fun whenEveryKeyRestsOnEveryModelNothingIsSentAndTheStopIsResting() = runTest {
        val rig = Rig(script = { _, _, _ -> error("must not be called") })
        rig.keys.observeAll().first().forEach { key -> listOf(Q, S20, S120).forEach { rig.keys.rest(key.id, it, NOW + 45_000) } }
        val batch = rig.run(listOf(item(1)))
        assertEquals(AiStop.Resting(NOW + 45_000), batch.stop)
        assertEquals(0, rig.provider.calls.size)
        assertEquals(0, rig.store.observeRequests(DAY).first()) // nothing was counted
    }

    @Test
    fun unreadableSecretsMeanNoKeyAndNoAttemptIsBurned() = runTest {
        val rig = Rig(script = { _, _, _ -> error("must not be called") })
        rig.keys.observeAll().first().forEach { rig.keys.delete(it.id) }
        assertEquals(AiStop.NoKey, rig.run(listOf(item(1))).stop)
        val lost = Rig(secrets = listOf("gsk_one"), script = { _, _, _ -> error("must not be called") })
        val id = lost.keys.observeAll().first().single().id
        val broken = object : com.stashista.core.model.AiKeyRepository by lost.keys {
            override suspend fun secret(id: Long) = com.stashista.core.model.Outcome.Failed(com.stashista.core.model.Failure.SECRET_LOST)
        }
        val jobs = DefaultAiJobs(lost.provider, broken, lost.store, lost.settingsRepo, now = { NOW }, today = { DAY }, pause = {})
        assertEquals(AiStop.NoKey, jobs.run(AiJob.SORT, listOf(item(1)), emptyList(), false).stop)
        assertEquals(0, lost.provider.calls.size + (id * 0).toInt())
    }

    @Test
    fun everyModelUnavailableMarksTheListStaleAndIsAProviderProblem() = runTest {
        val rig = Rig { _, _, _ -> AiReply.ModelUnavailable }
        assertEquals(AiStop.ProviderProblem, rig.run(listOf(item(1))).stop)
        assertEquals(0L, rig.store.models("groq")?.checkedAt)
        rig.run(listOf(item(2))) // the list is read again because it is stale and something is left to ask
        assertEquals(1, rig.provider.listCalls)
    }

    @Test
    fun aRunSendsAtMostSixRequests() = runTest {
        val rig = Rig(secrets = listOf("a", "b", "c", "d")) { _, _, _ -> AiReply.ServerError }
        rig.run(listOf(item(1)))
        assertEquals(6, rig.provider.calls.size)
    }

    @Test
    fun theKeyTestCannotBeRunAsAJobAndNeedsNoSwitch() = runTest {
        val rig = Rig(AppSettings(aiOn = false), secrets = listOf("gsk_one"))
        assertTrue(rig.run(listOf(item(1)), job = AiJob.TEST).answers.isEmpty())
        assertEquals(0, rig.provider.calls.size)
        val id = rig.keys.observeAll().first().single().id
        assertIs<KeyTest.Works>(rig.jobs.testKey(id)) // AI off does not stop a key test
    }

    @Test
    fun aKeyThatTheModelListRefusesFailsTheTestWithoutAChatRequest() = runTest {
        val rig = Rig(secrets = listOf("gsk_one"), withModelList = false)
        val refusing = object : com.stashista.core.model.AiProvider by rig.provider {
            override suspend fun listModels(key: String): AiReply<List<String>> = AiReply.KeyRejected
        }
        val jobs = DefaultAiJobs(refusing, rig.keys, rig.store, rig.settingsRepo, now = { NOW }, today = { DAY }, pause = {})
        val id = rig.keys.observeAll().first().single().id
        assertEquals(KeyTest.Failed(null), jobs.testKey(id))
        assertEquals(0, rig.provider.calls.size)
        assertEquals(KeyState.NOT_WORKING, rig.keys.observeAll().first().single().state)
    }

    @Test
    fun theModelListIsNotReadWhenEveryLinkComesFromTheCache() = runTest {
        val rig = Rig(withModelList = false)
        rig.run(listOf(item(1)))
        assertEquals(1, rig.provider.listCalls)
        rig.store.putModels("groq", com.stashista.core.model.ModelList(emptyList(), 0)) // stale on purpose
        rig.run(listOf(item(1)))
        assertEquals(1, rig.provider.listCalls) // nothing to ask: no list call, no chat call
        assertEquals(1, rig.provider.calls.size)
    }

    @Test
    fun aTypedKeyIsTestedWithoutBeingSavedMarkedOrRestedAndTheNoteNamesTheRefusedModel() = runTest {
        val rig = Rig(AppSettings(aiOn = false), secrets = listOf("gsk_saved")) { _, key, req ->
            if (key == "gsk_typed" && req.model == Q) AiReply.ModelUnavailable else if (key == "gsk_typed") ok("OK") else AiReply.KeyRejected
        }
        assertEquals(KeyTest.Works(S20, "OK", Q), rig.jobs.testSecret("gsk_typed"))
        assertEquals(listOf("gsk_typed", "gsk_typed"), rig.provider.calls.map { it.key })
        assertEquals(1, rig.provider.listCalls) // the list is refreshed first and saved
        assertEquals(listOf(Q, S20, S120), rig.store.models("groq")?.models)
        assertEquals(1, rig.keys.observeAll().first().size) // nothing stored
        rig.provider.script = { _, _, _ -> AiReply.KeyRejected }
        assertEquals(KeyTest.Failed(null), rig.jobs.testSecret("gsk_typed"))
        assertEquals(KeyState.OK, rig.keys.observeAll().first().single().state) // the saved key is untouched
        rig.provider.script = { _, _, _ -> AiReply.RateLimited(NOW + 1_000) }
        rig.jobs.testSecret("gsk_typed")
        assertEquals(null, rig.keys.observeAll().first().single().restingUntil)
    }

    @Test
    fun refreshingWithATypedKeyTriesItFirstAndSavesTheList() = runTest {
        val tried = mutableListOf<String>()
        val rig = Rig(secrets = listOf("gsk_saved"), withModelList = false)
        val spy = object : com.stashista.core.model.AiProvider by rig.provider {
            override suspend fun listModels(key: String): AiReply<List<String>> {
                tried += key
                return if (key == "gsk_typed") AiReply.KeyRejected else rig.provider.listModels(key)
            }
        }
        val jobs = DefaultAiJobs(spy, rig.keys, rig.store, rig.settingsRepo, now = { NOW }, pause = {})
        assertEquals(com.stashista.core.model.Outcome.Ok(listOf(Q, S20, S120)), jobs.refreshModels("gsk_typed"))
        assertEquals(listOf("gsk_typed", "gsk_saved"), tried)
        assertEquals(KeyState.OK, rig.keys.observeAll().first().single().state)
        assertEquals(listOf(Q, S20, S120), rig.store.models("groq")?.models)
    }

    @Test
    fun theDayKeyIsThePhonesLocalDate() = runTest {
        val rig = Rig(secrets = listOf("gsk_one"))
        val late = DefaultAiJobs(rig.provider, rig.keys, rig.store, rig.settingsRepo, now = { 1_700_000_000_000L }, zone = java.time.ZoneId.of("Pacific/Kiritimati"), pause = {})
        late.run(AiJob.SORT, listOf(item(1)), emptyList(), false)
        // 2023-11-14 22:13 UTC is already the 15th at UTC+14
        assertEquals(1, rig.store.observeRequests("2023-11-15").first())
        assertEquals(0, rig.store.observeRequests("2023-11-14").first())
    }

    @Test
    fun aRefusedModelDoesNotHideThatTheOthersAnsweredWithJunk() = runTest {
        val rig = Rig(AppSettings(aiOn = true, aiModels = mapOf(AiJob.SORT to S120)), secrets = listOf("gsk_one")) { _, _, req ->
            if (req.model == S120) AiReply.ModelUnavailable else ok("sorry, no")
        }
        val batch = rig.run(listOf(item(1)))
        assertEquals(null, batch.stop) // the caller counts an attempt, so the link cannot retry forever
        assertEquals(3, rig.provider.calls.size)
    }

    @Test
    fun aSavedKeyThatTheModelListRefusesIsMarkedNotWorking() = runTest {
        val rig = Rig(secrets = listOf("gsk_saved"), withModelList = false)
        val refusing = object : com.stashista.core.model.AiProvider by rig.provider {
            override suspend fun listModels(key: String): AiReply<List<String>> = AiReply.KeyRejected
        }
        val jobs = DefaultAiJobs(refusing, rig.keys, rig.store, rig.settingsRepo, now = { NOW }, pause = {})
        assertIs<com.stashista.core.model.Outcome.Failed>(jobs.refreshModels(null))
        assertEquals(KeyState.NOT_WORKING, rig.keys.observeAll().first().single().state)
    }
}
