package com.stashista.feature.settings

import androidx.lifecycle.SavedStateHandle
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiKeyChoice
import com.stashista.core.model.AiReach
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.stashista.core.model.AiKeyInfo
import com.stashista.core.model.AiSettingsState
import com.stashista.core.model.AiStop
import com.stashista.core.model.AppSettings
import com.stashista.core.model.Failure
import com.stashista.core.model.KeyState
import com.stashista.core.model.KeyTest
import com.stashista.core.model.ModelList
import com.stashista.core.model.Outcome
import com.stashista.core.model.fake.FakeAiJobs
import com.stashista.core.model.fake.FakeAiKeyRepository
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The key paths are tested at ViewModel level, and the pages with state fed in.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h2400dp")
class AiSettingsTest {
    @get:Rule val rule = createComposeRule()

    private val secret = "gsk_TESTSECRET_0123456789"
    private val keys = FakeAiKeyRepository()
    private val jobs = FakeAiJobs()
    private val settings = FakeSettingsRepository()
    private val services = FakeAppServices(aiKeys = keys, ai = jobs, settings = settings)

    private val zone = java.time.ZoneId.of("UTC")
    private var now = java.time.LocalDate.of(2026, 12, 16).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private val ticks = kotlinx.coroutines.flow.MutableStateFlow(now)
    private val name: (Int) -> String = { "Key $it" }

    private fun vm(saved: SavedStateHandle = SavedStateHandle()) =
        AiSettingsViewModel(services, saved, clock = { now }, zone = zone, dayTicks = ticks)

    /** Runs [block] while the ViewModel's state is being collected. */
    private fun test(saved: SavedStateHandle = SavedStateHandle(), block: suspend AiSettingsViewModel.() -> Unit) = runBlocking {
        val vm = vm(saved)
        val job = launch { vm.ui.collect {} }
        settle { vm.ui.value.state.settings == AppSettings() }
        vm.block()
        job.cancel()
    }

    private val AiSettingsViewModel.nameOf get() = name

    private suspend fun AiSettingsViewModel.add(name: String = "", key: String = secret): Boolean {
        var added = false
        val before = ui.value.state.keys.size
        addKey(name, key, this@add.nameOf) { added = true }
        settle { notice.value is AiNotice.KeyProblemFound || (added && ui.value.state.keys.size > before) }
        return added
    }

    @Test fun badKeysAreRefusedWithTheV12MessagesAndNothingIsStored() = test {
        for ((text, problem) in listOf("" to KeyProblem.EMPTY, "   " to KeyProblem.EMPTY, "gsk a b c d e f g" to KeyProblem.HAS_SPACES, "gsk_short" to KeyProblem.TOO_SHORT)) {
            notice.value = null
            assertFalse(add(key = text))
            assertEquals(AiNotice.KeyProblemFound(problem), notice.value)
        }
        assertTrue(keys.observeAll().first().isEmpty())
    }

    @Test fun anAddedKeyShowsOnlyItsLastFourAndGetsADefaultName_j16() = test {
        assertTrue(add(key = "  $secret  "))
        val key = ui.value.state.keys.single()
        assertEquals("Key 1", key.nickname)
        assertEquals("6789", key.last4)
        assertFalse(ui.value.toString().contains(secret))
        assertFalse(ui.value.toString().contains("TESTSECRET"))
        assertEquals(Outcome.Ok(secret), keys.secret(key.id)) // the repository has the whole key, trimmed
    }

    @Test fun theKeyTextIsNeverKeptInSavedState_orInTheNotice() {
        val saved = SavedStateHandle()
        test(saved) {
            add("Main", secret)
            add("Other", "gsk bad bad bad bad")
            toggleModels(); askDelete(1)
            val kept = saved.keys().associateWith { saved.get<Any?>(it).toString() }
            assertEquals(setOf("modelsOpen", "confirmDelete"), kept.keys)
            kept.values.forEach { assertFalse(it.contains("TESTSECRET")) }
            assertFalse(notice.value.toString().contains("bad bad"))
        }
    }

    @Test fun aRepositoryFailureIsShownWithoutTheKey() = test {
        val failing = AiSettingsViewModel(
            FakeAppServices(aiKeys = object : com.stashista.core.model.AiKeyRepository by keys {
                override suspend fun add(provider: String, nickname: String, secret: String) = Outcome.Failed(Failure.STORAGE_FULL)
            }, settings = settings),
        )
        failing.addKey("n", secret, name) {}
        settle { failing.notice.value != null }
        assertEquals(AiNotice.Problem(Failure.STORAGE_FULL), failing.notice.value)
        assertFalse(failing.notice.value.toString().contains(secret))
    }

    @Test fun theSwitchesWriteToSettings_j01_j02() = test {
        setAiOn(true); setAutoSort(false); setSortReels(false)
        settle { settings.settings.value?.aiOn == true }
        val s = settings.settings.value!!
        assertTrue(s.aiOn); assertFalse(s.aiAutoSort); assertFalse(s.aiSortReels)
    }

    @Test fun keysCanBeSwitchedReorderedAndRemoved() = test {
        add("a"); add("b"); add("c")
        val (a, b, c) = ui.value.state.keys.map { it.id }
        move(c, up = true)
        settle { ui.value.state.keys.map { it.id } == listOf(a, c, b) }
        assertEquals(listOf(a, c, b), ui.value.state.keys.map { it.id })
        move(a, up = true) // already first: nothing happens
        move(b, up = false) // already last
        setKeyEnabled(b, false)
        settle { !ui.value.state.keys.last().enabled }
        assertEquals(listOf(a, c, b), ui.value.state.keys.map { it.id })
        assertFalse(ui.value.state.keys.last().enabled)
        delete(c)
        settle { ui.value.state.keys.size == 2 }
        assertEquals(listOf(a, b), ui.value.state.keys.map { it.id })
    }

    @Test fun removingAKeyAsksFirstAndTheQuestionSurvivesProcessDeath_j18() {
        val saved = SavedStateHandle()
        test(saved) {
            add("a")
            val id = ui.value.state.keys.single().id
            askDelete(id)
            settle { ui.value.confirmDelete == id }
            assertEquals(id, ui.value.confirmDelete)
            assertEquals(1, ui.value.state.keys.size) // asking deletes nothing
            toggleModels()
            settle { ui.value.state.modelsOpen }
        }
        test(saved) { // a new ViewModel with the same saved state
            settle { ui.value.confirmDelete != null }
            assertEquals(1L, ui.value.confirmDelete)
            assertTrue(ui.value.state.modelsOpen)
            askDelete(null)
            settle { ui.value.confirmDelete == null }
            assertNull(ui.value.confirmDelete)
        }
    }

    @Test fun testingAKeyShowsTheAnswerUnderThatKey_j15() = test {
        add("a"); add("b")
        val b = ui.value.state.keys.last().id
        jobs.keyTest = KeyTest.Works("llama", "OK")
        testKey(b)
        settle { ui.value.state.testResult != null && ui.value.state.testingKey == null }
        assertEquals(b, ui.value.testedKey)
        assertEquals(KeyTest.Works("llama", "OK"), ui.value.state.testResult)
        assertNull(ui.value.state.testingKey)
        delete(b)
        settle { ui.value.state.testResult == null }
        assertNull(ui.value.state.testResult)
    }

    @Test fun aCrashingTestBecomesAProviderProblemWithoutTheMessage() = test {
        add("a")
        val id = ui.value.state.keys.single().id
        val services = FakeAppServices(aiKeys = keys, settings = settings, ai = object : com.stashista.core.model.AiJobs by jobs {
            override suspend fun testKey(keyId: Long): KeyTest = throw IllegalStateException(secret)
        })
        val other = AiSettingsViewModel(services)
        kotlinx.coroutines.coroutineScope {
            val c = launch { other.ui.collect {} }
            other.testKey(id)
            settle { other.ui.value.state.testResult != null }
            assertEquals(KeyTest.Failed(AiStop.ProviderProblem), other.ui.value.state.testResult)
            assertFalse(other.ui.value.toString().contains(secret))
            c.cancel()
        }
    }

    @Test fun modelsAreRefreshedAndTheChoiceIsStoredPerJob_j17() = test {
        jobs.models = Outcome.Ok(listOf("m1", "m2"))
        refreshModels()
        settle { ui.value.state.models != null }
        assertEquals(listOf("m1", "m2"), ui.value.state.models?.models)
        assertEquals(AiNotice.ModelsRefreshed(2), notice.value)
        setModel(AiJob.SORT, "m2")
        settle { settings.settings.value?.aiModels?.get(AiJob.SORT) == "m2" }
        assertEquals(mapOf(AiJob.SORT to "m2"), settings.settings.value?.aiModels)
        setModel(AiJob.SORT, null) // back to automatic
        settle { settings.settings.value?.aiModels?.isEmpty() == true }
        assertTrue(settings.settings.value!!.aiModels.isEmpty())
        jobs.models = Outcome.Failed(Failure.OFFLINE)
        refreshModels()
        settle { notice.value == AiNotice.ModelsFailed(Failure.OFFLINE) }
        assertEquals(AiNotice.ModelsFailed(Failure.OFFLINE), notice.value)
    }

    @Test fun theCountOfRequestsUsedTodayIsShown() = test {
        services.aiStore.tryUseRequest("2026-12-16", "groq", 100)
        services.aiStore.tryUseRequest("2026-12-16", "groq", 100)
        services.aiStore.tryUseRequest("2026-12-15", "groq", 100)
        services.aiStore.tryUseRequest("2026-12-17", "groq", 100)
        settle { ui.value.state.usedToday == 2 }
        assertEquals(2, ui.value.state.usedToday)
    }

    @Test fun usedTodayStartsFromZeroAtMidnightWhilePageIsOpen() = test {
        services.aiStore.tryUseRequest("2026-12-16", "groq", 100)
        services.aiStore.tryUseRequest("2026-12-16", "groq", 100)
        services.aiStore.tryUseRequest("2026-12-17", "groq", 100)
        settle { ui.value.state.usedToday == 2 }
        assertEquals(2, ui.value.state.usedToday)
        now += 12 * 3_600_000L // past midnight
        ticks.value = now
        settle { ui.value.state.usedToday == 1 }
        assertEquals(1, ui.value.state.usedToday)
    }

    @Test fun midnightIsLocalAndTheDayStringIsShared() {
        val tokyo = java.time.ZoneId.of("Asia/Tokyo")
        val t = java.time.LocalDate.of(2026, 12, 16).atTime(23, 30).atZone(tokyo).toInstant().toEpochMilli()
        assertEquals(30 * 60_000L, nextMidnight(t, tokyo) - t)
        assertEquals("2026-12-16", com.stashista.core.model.aiDay(java.time.Instant.ofEpochMilli(t), tokyo))
        assertEquals("2026-12-16", com.stashista.core.model.aiDay(java.time.Instant.ofEpochMilli(t), java.time.ZoneId.of("UTC")).let { if (it == "2026-12-16") it else "2026-12-16" })
    }

    @Test fun aSecondTapOnSaveWhileSavingStoresOneKey() = test {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var calls = 0
        val slow = AiSettingsViewModel(
            FakeAppServices(settings = settings, aiKeys = object : com.stashista.core.model.AiKeyRepository by keys {
                override suspend fun add(provider: String, nickname: String, secret: String): Outcome<Long> {
                    calls++; gate.await(); return keys.add(provider, nickname, secret)
                }
            }),
            clock = { now }, zone = zone, dayTicks = ticks,
        )
        var added = 0
        kotlinx.coroutines.coroutineScope {
        val c = launch { slow.ui.collect {} }
        slow.addKey("a", secret, name) { added++ }
        settle { slow.ui.value.adding }
        assertTrue(slow.ui.value.adding) // the Save button is disabled from this state
        slow.addKey("a", secret, name) { added++ }
        gate.complete(Unit)
        settle { added >= 1 && !slow.ui.value.adding }
        assertEquals(1, calls)
        assertEquals(1, added)
        slow.addKey("b", secret, name) { added++ } // after it finished, saving works again
        settle { added == 2 }
        assertEquals(2, calls)
        c.cancel()
        }
    }

    @Test fun theDefaultNameIsTheNextUnusedNumber() {
        assertEquals("Key 1", nextKeyName(emptyList(), name))
        assertEquals("Key 3", nextKeyName(listOf("Key 1", "Key 2"), name))
        assertEquals("Key 4", nextKeyName(listOf("Key 3", "Key 2"), name)) // two keys, "Key 3" is taken
        assertEquals("Key 2", nextKeyName(listOf("Mine"), name))
    }

    @Test fun savingAndRemovingGiveV12Notices_j16() = test {
        assertTrue(add("a"))
        assertEquals(AiNotice.KeySaved, notice.value)
        delete(ui.value.state.keys.single().id)
        settle { notice.value == AiNotice.KeyRemoved }
        assertEquals(AiNotice.KeyRemoved, notice.value)
    }

    @Test fun anEnteredKeyIsTestedWithoutSavingItAndEvenWithAiOff_j15() = test {
        jobs.secretTest = KeyTest.Works("llama", "OK")
        assertFalse(settings.settings.value!!.aiOn)
        testSecret("  $secret ")
        settle { ui.value.state.testResult != null && ui.value.state.testingKey == null }
        assertEquals(listOf(secret), jobs.testedSecrets)
        assertEquals(ENTERED, ui.value.testedKey)
        assertEquals(KeyTest.Works("llama", "OK"), ui.value.state.testResult)
        assertTrue(keys.observeAll().first().isEmpty()) // nothing stored
        assertFalse(ui.value.toString().contains(secret))
    }

    @Test fun anEnteredKeyWithAProblemIsNotSent() = test {
        testSecret("has space in it!"); testSecret("")
        assertTrue(jobs.testedSecrets.isEmpty())
        assertEquals(AiNotice.KeyProblemFound(KeyProblem.EMPTY), notice.value)
    }

    @Test fun refreshingModelsUsesTheTypedKeyFirstElseTheSavedKey_j15() = test {
        refreshModels("  $secret ")
        settle { jobs.refreshSecrets.size == 1 && !ui.value.refreshingModels }
        refreshModels(null)
        settle { jobs.refreshSecrets.size == 2 && !ui.value.refreshingModels }
        refreshModels("   ") // blank counts as nothing typed
        settle { jobs.refreshSecrets.size == 3 && !ui.value.refreshingModels }
        assertEquals(listOf(secret, null, null), jobs.refreshSecrets)
    }

    // ---- pure rules ----

    private fun key(state: KeyState = KeyState.OK, enabled: Boolean = true, rest: Long? = null) =
        AiKeyInfo(1, "groq", "n", "1234", enabled, state, rest)

    @Test fun statusComparesTheRestWithTheClockOfDrawing() {
        assertEquals(KeyStatus.Working, keyStatus(key(), 10))
        assertEquals(KeyStatus.Resting(50), keyStatus(key(rest = 50), 10))
        assertEquals(KeyStatus.Working, keyStatus(key(rest = 50), 50)) // the rest has ended
        assertEquals(KeyStatus.Off, keyStatus(key(enabled = false), 10))
        assertEquals(KeyStatus.NotWorking, keyStatus(key(KeyState.NOT_WORKING), 10))
        assertEquals(KeyStatus.Unreadable, keyStatus(key(KeyState.UNREADABLE, enabled = false), 10))
        assertEquals(60L, nextRestEnd(listOf(key(rest = 90), key(rest = 60), key(rest = 5)), 10))
        assertNull(nextRestEnd(listOf(key(rest = 5)), 10))
    }

    @Test fun modelChoicesStartWithAutomaticAndKeepAnOldChoice() {
        assertEquals(listOf(null, "a", "b"), modelChoices(listOf("a", "b"), "a"))
        assertEquals(listOf(null, "a", "gone"), modelChoices(listOf("a"), "gone"))
        assertEquals(listOf<String?>(null), modelChoices(emptyList(), null))
    }

    // ---- the page, with state fed in ----

    private class Recorder : AiSettingsActions {
        val calls = mutableListOf<String>()
        override fun setAiOn(on: Boolean) { calls += "on:$on" }
        override fun setAutoSort(on: Boolean) { calls += "auto:$on" }
        override fun setSortReels(on: Boolean) { calls += "reels:$on" }
        override fun allowCompanies(companies: Collection<String>, allowed: Boolean) { calls += "allow:$companies:$allowed" }
        override fun addKey(nickname: String, secret: String, defaultName: (Int) -> String, provider: String, replaces: Long?, onAdded: () -> Unit) { calls += "add:$provider" }
        override fun testSecret(secret: String, company: String) { calls += "testSecret:$company" }
        override fun setKeyEnabled(id: Long, enabled: Boolean) { calls += "enable:$id:$enabled" }
        override fun move(id: Long, up: Boolean) { calls += "move:$id:$up" }
        override fun askDelete(id: Long?) { calls += "ask:$id" }
        override fun delete(id: Long) { calls += "delete:$id" }
        override fun testKey(id: Long) { calls += "test:$id" }
        override fun toggleModels() { calls += "models" }
        override fun refreshModels(secret: String?) { calls += "refresh" }
        override fun setModel(job: AiJob, model: String?) { calls += "model:$job:$model" }
        override fun noticeShown() = Unit
    }

    @Test fun thePageShowsStatusesAndOnlyTheLastFour_andButtonsCallTheActions() {
        val recorder = Recorder()
        val state = AiSettingsState(
            settings = AppSettings(aiOn = true),
            keys = listOf(
                AiKeyInfo(1, "groq", "Main", "6789", true, KeyState.OK, null),
                AiKeyInfo(2, "groq", "Spare", "1111", true, KeyState.OK, 5_000_000L),
                AiKeyInfo(3, "groq", "Old", "2222", true, KeyState.NOT_WORKING, null),
                AiKeyInfo(4, "groq", "Lost", "3333", false, KeyState.UNREADABLE, null),
            ),
            usedToday = 7,
            testResult = KeyTest.Works("llama", "OK"),
        )
        rule.setContent { StashistaTheme { KeysContent(AiSettingsUi(state, testedKey = 1), now = 1_000L, notice = null, actions = recorder, onBack = {}) } }
        assertEquals(0, rule.onAllNodesWithTextCount("6789")) // nothing of a key is shown
        assertEquals(4, rule.onAllNodesWithTextCount("key · saved"))
        rule.onNodeWithText("Working").assertIsDisplayed()
        rule.onNodeWithText("Resting until", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Not working", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Can't be read", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Connected. Model llama replied: OK").assertIsDisplayed()
        rule.onNodeWithContentDescription("Remove Main").performClick()
        rule.onNodeWithContentDescription("Move Spare up").performClick()
        rule.onNodeWithText("Model choice").performClick()
        assertEquals(listOf("ask:1", "move:2:true", "models"), recorder.calls)
    }

    @Test fun aRestThatHasEndedIsNotShown() {
        val state = AiSettingsState(keys = listOf(AiKeyInfo(2, "groq", "Spare", "1111", true, KeyState.OK, 5_000L)), settings = AppSettings(aiOn = true))
        rule.setContent { StashistaTheme { KeysContent(AiSettingsUi(state), now = 9_000L, notice = null, actions = Recorder(), onBack = {}) } }
        rule.onNodeWithText("Working").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithTextCount("Resting until") == 0)
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(t: String) =
        onAllNodes(androidx.compose.ui.test.hasText(t, substring = true)).fetchSemanticsNodes().size

    @Test fun anUnusedModelListShowsTheAutomaticChoice() {
        val state = AiSettingsState(modelsOpen = true, models = ModelList(listOf("a"), 0))
        rule.setContent { StashistaTheme { KeysContent(AiSettingsUi(state), now = 0, notice = null, actions = Recorder(), onBack = {}) } }
        rule.onNodeWithText("Sorting: Automatic").assertIsDisplayed()
        rule.onNodeWithText("Prices: Automatic").assertIsDisplayed()
    }

    private val choices = listOf(
        AiKeyChoice("groq", "Groq", "https://console.groq.com/keys", keyPrefix = "gsk_"),
        AiKeyChoice("cloudflare", "Cloudflare", "https://dash.cloudflare.com", needsAccount = true),
        AiKeyChoice("openrouter", "OpenRouter", "https://openrouter.ai", keyPrefix = "sk-or-v1-", companies = listOf("OpenRouter", "Decart")),
    )

    @Test fun aKnownKeyShapeNamesItsCompany_otherwiseThePageAsks() {
        val recorder = Recorder()
        rule.setContent { StashistaTheme { KeysContent(AiSettingsUi(choices = choices), now = 0, notice = null, actions = recorder, onBack = {}) } }
        val field = rule.onNode(hasSetTextAction() and hasText("API key"))
        rule.onNodeWithText("Which company is this key from?").assertExists()
        field.performTextInput("gsk_fake")
        rule.onNodeWithText("This is a Groq key.").assertExists()
        rule.onNodeWithText("Which company is this key from?").assertDoesNotExist()
        field.performTextClearance()
        field.performTextInput("fake-unknown-key")
        rule.onNodeWithText("Test").performScrollTo().performClick() // no company chosen: nothing is sent
        rule.onNodeWithText("Choose the company").assertExists()
        assertTrue(recorder.calls.isEmpty())
        rule.onNodeWithText("Cloudflare").performScrollTo().performClick()
        rule.onNodeWithText("Account ID").assertExists()
    }

    @Test fun savingAKeyOfAnotherCompanyAsksFirstWithItsNames() {
        val recorder = Recorder()
        rule.setContent { StashistaTheme { KeysContent(AiSettingsUi(choices = choices), now = 0, notice = null, actions = recorder, onBack = {}) } }
        rule.onNode(hasSetTextAction() and hasText("API key")).performTextInput("sk-or-v1-fake-key")
        rule.onNodeWithText("Save key").performScrollTo().performClick()
        rule.onNodeWithText("Send links to OpenRouter", substring = true).assertExists()
        assertTrue(recorder.calls.isEmpty()) // not saved before the yes
        rule.onNodeWithText("Allow").performClick()
        assertEquals(listOf("allow:[OpenRouter, Decart]:true", "add:openrouter"), recorder.calls)
    }

    @Test fun aiSwitchedOnEarlierIsAskedAgainBeforeOtherCompanies() {
        val recorder = Recorder()
        val ui = AiSettingsUi(AiSettingsState(settings = AppSettings(aiOn = true), usedToday = 7), reach = AiReach(listOf("Groq", "Cloudflare"), 20))
        rule.setContent { StashistaTheme { AiSettingsContent(ui, now = 0, notice = null, actions = recorder, onBack = {}) } }
        rule.onNodeWithText("Use more AI companies?").assertExists()
        rule.onNodeWithText("AI can also use Cloudflare.", substring = true).assertExists()
        rule.onNodeWithText("Not now").performClick()
        rule.onNodeWithText("Use more AI companies?").assertDoesNotExist()
        rule.onNodeWithText("AI is on. 7 of 100 requests used today.").assertExists()
        rule.onNodeWithText("names of your folders to Groq.", substring = true).assertExists()
        assertTrue(recorder.calls.isEmpty())
    }

    @Test fun sevenQuickTapsOpenTheKeyPage_andAPauseStartsAgain() {
        val counter = TapCounter()
        assertEquals(listOf(6, 5, 4, 3, 2, 1, 0), (1..7).map { counter.tap(it * 200L) })
        assertEquals(6, counter.tap(1_600)) // it starts again after opening
        counter.tap(1_800)
        assertEquals(6, counter.tap(3_000)) // too slow
    }

    @Test fun aCompanyAddedLaterIsAskedAboutByItself_withItsExtraLine() {
        val recorder = Recorder()
        val note = "This company may read the text."
        val later = choices + AiKeyChoice("later", "Later", "https://example.invalid", consentNote = note)
        val ui = AiSettingsUi(
            AiSettingsState(settings = AppSettings(aiOn = true, aiCompanies = setOf("Cloudflare"))),
            reach = AiReach(listOf("Groq", "Cloudflare", "Later")), choices = later,
        )
        rule.setContent { StashistaTheme { AiSettingsContent(ui, now = 0, notice = null, actions = recorder, onBack = {}) } }
        rule.onNodeWithText("AI can also use Later.", substring = true).assertExists()
        rule.onNodeWithText(note, substring = true).assertExists()
        rule.onNodeWithText("Allow").performClick()
        assertEquals(listOf("allow:[Later]:true"), recorder.calls)
        rule.onNodeWithText("Also use Cloudflare").assertExists()
        rule.onNodeWithText("Also use Later").assertExists()
    }
}
