package com.stashista.core.ai

import kotlinx.coroutines.runBlocking
import com.stashista.core.model.AiStop
import com.stashista.core.model.AppSettings
import com.stashista.core.model.KeyTest
import com.stashista.core.model.Outcome
import com.stashista.core.model.recognise
import com.stashista.core.model.fake.FakeAiKeyRepository
import com.stashista.core.model.fake.FakeAiStore
import com.stashista.core.model.fake.FakeSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.After
import org.junit.Test
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The built-in keys against one local server per company, through the real provider and jobs. */
class BuiltInAiTest {
    private class Notes : AiNotes {
        val values = mutableMapOf<String, Long>()
        override fun get(name: String) = values[name] ?: 0
        override fun put(name: String, value: Long) { values[name] = value }
    }

    /** A company that answers every item, or with [fault]. */
    private class Company(val service: AiService) {
        val seen = mutableListOf<RecordedRequest>()
        var fault: MockResponse? = null
        val server = MockWebServer().also { s ->
            s.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    synchronized(seen) { seen += request }
                    return fault ?: MockResponse.Builder().code(200).body(answer(request.body!!.utf8())).build()
                }
            }
            s.start()
        }

        private fun answer(body: String): String {
            val user = JSONObject(body).getJSONArray("messages").getJSONObject(1).getString("content")
            val items = JSONObject(user).getJSONArray("items").length()
            val text = results(*(1..items).map { """{"n":$it,"title":"Title $it"}""" }.toTypedArray())
            return """{"choices":[{"message":{"content":${JSONObject.quote(text)}}}],"usage":{"total_tokens":50}}"""
        }

        fun fail(code: Int, body: String = "{}", vararg headers: Pair<String, String>) {
            fault = MockResponse.Builder().code(code).body(body).also { b -> headers.forEach { b.setHeader(it.first, it.second) } }.build()
        }
    }

    private var time = NOW
    private var day = DAY
    private val notes = Notes()
    private val own = FakeAiKeyRepository()
    private val store = FakeAiStore { time }
    private val all = AiService.entries.map(::Company).associateBy { it.service }
    private val client = OkHttpClient.Builder().readTimeout(300, TimeUnit.MILLISECONDS).build()
    private val secrets = AiService.entries.associateWith { "fake-${it.id}-secret" }

    private fun provider(service: AiService) = OpenAiCompatibleProvider(client, service, all.getValue(service).server.url("/v1").toString(), now = { time })

    private val everyCompany = AiService.entries.flatMap { it.companies }.toSet()
    private val settings = FakeSettingsRepository(AppSettings(aiOn = true, aiDailyLimit = 100, aiCompanies = everyCompany))

    private val jobs = DefaultAiJobs(
        provider(AiService.GROQ), own, store, settings,
        now = { time }, today = { day }, pause = {},
        builtInKeys = secrets.map { (s, key) -> CompanyKey(s, key, "acc1") }, notes = notes, random = Random(7),
        providerOf = { provider(it.service) },
    )

    private val order = BuiltInAi(secrets.map { (s, k) -> CompanyKey(s, k, "acc1") }, notes, { time }, { day }, Random(7)) { provider(it.service) }.order()
    private val first = all.getValue(order[0])
    private val second = all.getValue(order[1])
    private val third = all.getValue(order[2])
    private var nextId = 0L

    private suspend fun run(links: Int = 1) = jobs.run(com.stashista.core.model.AiJob.SORT, List(links) { item(++nextId) }, emptyList(), false)

    @Test
    fun linksGoOnlyToGroqUntilTheOtherCompaniesAreAllowed() = runBlocking {
        settings.update { it.copy(aiCompanies = emptySet()) } // AI switched on in 1.1.0: only Groq was named
        own.add("openrouter", "mine", "fake-own-secret-key")
        val others = all.values.filter { it.service != AiService.GROQ }
        all.getValue(AiService.GROQ).fail(429, headers = arrayOf("retry-after" to "600"))
        run()
        assertTrue(others.all { it.server.requestCount == 0 }) // neither the own key nor a built-in one
        assertTrue(all.getValue(AiService.GROQ).server.requestCount > 0)

        settings.update { it.copy(aiCompanies = setOf("OpenRouter")) } // half of a pair is not enough
        time += 1_000
        run()
        assertTrue(others.all { it.server.requestCount == 0 })

        settings.update { it.copy(aiCompanies = everyCompany) }
        time += 1_000
        assertEquals(1, run().answers.size)
        assertEquals(1, all.getValue(AiService.OPENROUTER).server.requestCount)
    }

    @After
    fun close() = all.values.forEach { it.server.close() }

    @Test
    fun aUsedUpCompanyRestsUntilItsResetAndTheNextOneAnswers() = runTest {
        first.fail(429, "{}", "retry-after" to "3600")
        assertEquals(1, run().answers.size)
        val asked = first.seen.size
        assertEquals(first.service.models.size, asked) // every model of the company has its own limit
        assertEquals(1, second.seen.size)
        run()
        assertEquals(asked, first.seen.size) // still resting
        first.fault = null
        time += 3_600_000L + 360_000 + 1 // the reset time and the largest random extra
        run()
        assertEquals(asked + 1, first.seen.size)
    }

    @Test
    fun withoutAResetTimeTheWaitGrowsAndIsRandom() = runTest {
        first.fail(503)
        run()
        val one = notes.values.filterKeys { it.startsWith("rest:") }.values.single() - time
        assertTrue(one in 30_000..90_000, "first wait $one")
        repeat(3) { time += 6 * 3_600_000L; run() }
        val four = notes.values.filterKeys { it.startsWith("rest:") }.values.single() - time
        assertTrue(four in 240_000..720_000, "fourth wait $four")
        assertEquals(4, first.seen.size) // a server error goes to the next company, not to the same one again
    }

    @Test
    fun aRejectedKeyIsOffForADayAndNotForEver() = runTest {
        first.fail(401)
        assertEquals(1, run().answers.size)
        time += 86_400_000L - 1
        run()
        assertEquals(1, first.seen.size)
        time += 2
        run()
        assertEquals(2, first.seen.size)
    }

    @Test
    fun whenNobodyIsLeftTheLinksOnlyWaitAndFairUseIsNotCharged() = runTest {
        all.values.forEach { it.fail(429, "{}", "retry-after" to "600") }
        val batch = run()
        assertTrue(batch.answers.isEmpty())
        assertTrue(assertIs<AiStop.Resting>(batch.stop).until in time + 600_000..time + 660_000) // a stop never burns an attempt
        assertEquals(0, notes.get("dayLinks"))
    }

    @Test
    fun aSlowCompanyIsSkippedAndNoConnectionAnywhereIsOffline() = runTest {
        first.fault = MockResponse.Builder().code(200).body("{}").headersDelay(2, TimeUnit.SECONDS).build()
        assertEquals(1, run().answers.size)
        all.values.forEach { it.server.close() }
        time += 86_400_000L
        assertEquals(AiStop.Offline, run().stop)
    }

    @Test
    fun cloudflareAndOpenRouterTellTheirResetTimeInTheirOwnWay() = runTest {
        val cloudflare = all.getValue(AiService.CLOUDFLARE)
        cloudflare.fail(429, """{"success":false,"errors":[{"code":3036,"message":"You have used up your daily free allocation of 10,000 neurons."}]}""")
        val request = com.stashista.core.model.AiRequest("m", "s", "u", 10, json = true, temperature = 0.0)
        val midnight = (time / 86_400_000L + 1) * 86_400_000L
        assertEquals(com.stashista.core.model.AiReply.RateLimited(midnight), provider(AiService.CLOUDFLARE).complete("k", request))
        all.getValue(AiService.OPENROUTER).fail(429, "{}", "X-RateLimit-Reset" to "${time + 5_000}")
        assertEquals(com.stashista.core.model.AiReply.RateLimited(time + 5_000), provider(AiService.OPENROUTER).complete("k", request))
    }

    @Test
    fun phonesStartAtDifferentCompaniesAndEachKeepsItsOrder() {
        val starts = (1..300).map { phone ->
            val own = Notes()
            fun order() = BuiltInAi(secrets.map { (s, k) -> CompanyKey(s, k, "a") }, own, { NOW }, { DAY }, Random(phone)) { provider(it.service) }.order()
            order().also { assertEquals(it, order()) }.first()
        }
        AiService.entries.forEach { s -> assertTrue(starts.count { it == s } in 70..130, "$s: ${starts.count { it == s }} of 300") }
    }

    @Test
    fun aPhoneSortsFiveLinksAMinuteAndTwentyADayInOneRequestEach() = runTest {
        val batch = run(links = 12)
        assertEquals(5, batch.answers.size)
        assertEquals(AiStop.Resting(time + 60_000), batch.stop) // the other seven wait, unburned
        assertEquals(1, all.values.sumOf { it.seen.size })
        assertEquals(AiStop.Resting(time + 60_000), run().stop)
        repeat(3) { time += 60_000; assertEquals(5, run(links = 5).answers.size) }
        time += 60_000
        assertEquals(AiStop.DailyLimit, run().stop)
        assertEquals(4, all.values.sumOf { it.seen.size })
        day = "2026-12-17"
        assertEquals(1, run().answers.size)
    }

    @Test
    fun theOwnKeyGoesFirstWithoutFairUseAndTheBuiltInKeysStepIn() = runTest {
        own.add("groq", "mine", "fake-own-secret")
        assertEquals(20, run(links = 20).answers.size)
        assertEquals("Bearer fake-own-secret", all.getValue(AiService.GROQ).seen.single { it.url.encodedPath.endsWith("completions") }.headers["Authorization"])
        assertEquals(0, notes.get("dayLinks"))
        own.observeAll().first().forEach { k -> ModelPick.order(com.stashista.core.model.AiJob.SORT, emptyList()).forEach { own.rest(k.id, it, time + 9_000) } }
        assertEquals(1, run().answers.size)
        assertEquals(1, notes.get("dayLinks"))
    }

    @Test
    fun eachKeyGoesOnlyToItsOwnCompanyAndIsInNoText() = runTest {
        all.values.forEach { it.fail(500, """{"error":{"message":"${secrets.values.joinToString()}"}}""") }
        val shown = listOf(run(), jobs.reach.first(), jobs.keyChoices, jobs, secrets.map { (s, k) -> CompanyKey(s, k, "acc1") }, notes.values, store.observeRequests(day).first()).joinToString()
        for ((service, secret) in secrets) {
            assertFalse(secret in shown)
            for (company in all.values) for (r in company.seen) {
                assertEquals(company.service == service, r.headers["Authorization"] == "Bearer $secret")
                assertFalse(secret in r.url.toString() + r.body!!.utf8())
            }
            assertEquals(service.host, okhttp3.HttpUrl.Builder().scheme("https").host(service.host).build().host)
            assertTrue(service.baseUrl("acc1").startsWith("https://${service.host}/"))
        }
        assertTrue(all.values.all { it.seen.isNotEmpty() })
        assertFalse(AiService.CLOUDFLARE.accepts("x/../../evil"))
    }

    @Test
    fun everyCompanyThatReceivesLinksIsNamed() = runTest {
        assertEquals(listOf("Groq", "Cloudflare", "OpenRouter", "Decart"), jobs.reach.first().companies)
        assertEquals(20, jobs.reach.first().builtInLinksADay)
        val body = JSONObject(AiService.OPENROUTER.extraBody).getJSONObject("provider") // the pin that keeps the list true
        assertEquals("""["decart"]""", body.getJSONArray("only").toString())
        assertEquals("deny", body.getString("data_collection"))
    }

    @Test
    fun anOwnKeyOfAnyCompanyIsRecognisedTestedAndUsedFirst() = runTest {
        val choices = jobs.keyChoices
        assertEquals("groq", choices.recognise(" gsk_x")?.id)
        assertEquals("openrouter", choices.recognise("sk-or-v1-x")?.id)
        assertEquals(null, choices.recognise("sk-x")) // many companies use this shape: the person chooses
        val cloudflare = choices.single { it.needsAccount }
        val saved = cloudflare.secret(" fake-own-token ", " acc2 ")
        val server = all.getValue(AiService.CLOUDFLARE)
        assertIs<KeyTest.Failed>(jobs.testSecret(cloudflare.id, "fake-own-token")) // no account: nothing is sent
        assertEquals(0, server.seen.size)
        own.add(cloudflare.id, "mine", saved)
        assertEquals(7, run(links = 7).answers.size) // no fair use for an own key
        assertEquals("Bearer fake-own-token", server.seen.single().headers["Authorization"])
        assertEquals(1, all.values.sumOf { it.seen.size })
        assertEquals("fake-own-token" to "acc2", CompanyKey.of(AiService.CLOUDFLARE, saved)!!.let { it.secret to it.account })
        server.fail(401)
        assertEquals(KeyTest.Failed(null), jobs.testKey(own.observeAll().first().single().id))
        assertIs<Outcome.Ok<*>>(jobs.refreshModelsOf(cloudflare.id))
    }
}
