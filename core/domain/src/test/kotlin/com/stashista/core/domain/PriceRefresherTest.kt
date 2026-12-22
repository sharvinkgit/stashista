package com.stashista.core.domain

import com.stashista.core.domain.net.LocalSites
import com.stashista.core.domain.net.page
import com.stashista.core.model.AiAnswer
import com.stashista.core.model.AiJob
import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.fake.FakeAiJobs
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.fakeLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Test
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PARITY G11, FIX-03, FIX-04: refreshing product prices. The run is on a real scope because the pages are read for real. */
class PriceRefresherTest {
    private val sites = LocalSites()
    private val repo = FakeLinkRepository()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val priced = samplePage("jsonld-product.html")
    private val noPrice = "<html><title>Nothing here</title><body><p>Come back later</p></body></html>"

    @After
    fun close() {
        scope.cancel()
        sites.close()
    }

    private suspend fun product(path: String, price: String? = null): Long {
        val url = sites.httpUrl(path)
        return repo.save(
            fakeLink(url, "Item", "Shopping/Products", LinkCategory.PRODUCT)
                .copy(canonicalKey = CanonicalKeys.keyOf(url), domain = "shop.example", price = price),
        ).id
    }

    private fun refresher(ai: FakeAiJobs? = null) = PriceRefresher(scope, repo, Scraper(sites.client()), HostThrottle(0), ai, pauseMillis = 0)

    private suspend fun PriceRefresher.finish() = state.first { !it.running }

    private suspend fun PriceRefresher.runOn(ids: List<Long>?) {
        assertTrue(refresh(ids))
        finish()
    }

    @Test
    fun aMissingPriceIsFilledInAndCounted() = runTest {
        val id = product("/a")
        sites.http.enqueue(page(priced))
        val r = refresher()
        r.runOn(listOf(id))
        assertEquals("₹1,299", repo.get(id)!!.price)
        val s = r.state.value
        assertEquals(listOf(false, 1, 1, 1), listOf(s.running, s.done, s.total, s.updated))
    }

    @Test
    fun aKnownPriceIsNeverClearedWhenNothingIsFound() = runTest {
        val id = product("/a", price = "₹500")
        sites.http.enqueue(page(noPrice))
        val r = refresher()
        r.runOn(listOf(id))
        assertEquals("₹500", repo.get(id)!!.price)
        assertEquals(0, r.state.value.updated)
    }

    @Test
    fun noIdsMeansEveryProductWithoutAPrice() = runTest {
        val missing = product("/a")
        val has = product("/b", price = "₹7")
        sites.http.enqueue(page(priced))
        refresher().runOn(null)
        assertEquals(1, sites.http.requestCount)
        assertEquals("₹1,299", repo.get(missing)!!.price)
        assertEquals("₹7", repo.get(has)!!.price)
    }

    @Test
    fun onlyOneRunAtATime() = runTest {
        val id = product("/a")
        sites.http.enqueue(MockResponse.Builder().code(200).setHeader("Content-Type", "text/html").body(priced).headersDelay(300, TimeUnit.MILLISECONDS).build())
        val r = refresher()
        assertTrue(r.refresh(listOf(id)))
        assertFalse(r.refresh(listOf(id))) // the first has not finished
        r.finish()
        r.runOn(emptyList()) // a finished run makes room
    }

    @Test
    fun aHostThatSaysTooManyRequestsRestsSoTheOthersAreNotAsked() = runTest {
        val a = product("/a")
        val b = product("/b")
        sites.http.enqueue(MockResponse.Builder().code(429).body("slow down").setHeader("Content-Type", "text/html").build())
        val r = refresher()
        r.runOn(listOf(a, b))
        assertEquals(1, sites.http.requestCount)
        assertNull(repo.get(a)!!.price)
        assertEquals(2, r.state.value.done)
    }

    @Test
    fun aLinkThatIsNotAProductIsSkipped() = runTest {
        val url = sites.httpUrl("/page")
        val id = repo.save(fakeLink(url, "Page").copy(canonicalKey = CanonicalKeys.keyOf(url), domain = "shop.example")).id
        refresher().runOn(listOf(id))
        assertEquals(0, sites.http.requestCount)
    }

    @Test
    fun aPriceChangedByTheUserWhileThePageWasReadIsKept() = runTest {
        val id = product("/a")
        sites.http.enqueue(MockResponse.Builder().code(200).setHeader("Content-Type", "text/html").body(noPrice).headersDelay(300, TimeUnit.MILLISECONDS).build())
        val r = refresher()
        assertTrue(r.refresh(listOf(id)))
        repo.mutate(id) { it.copy(price = "₹42") } // while the page is still being read
        r.finish()
        assertEquals("₹42", repo.get(id)!!.price)
    }

    @Test
    fun aiGetsFiveProductsARequestAndIsLeftAloneAfterAStop() = runTest {
        val ids = (1..12).map { product("/p$it") }
        repeat(24) { sites.http.enqueue(page(noPrice)) }
        val ai = FakeAiJobs().also { it.ready.value = true }
        ids.forEach { ai.answers[it] = AiAnswer(price = "₹899") }
        val r = refresher(ai)
        r.runOn(ids)
        assertEquals(listOf(5, 5, 2), ai.runs.map { it.second.size })
        assertEquals(12, r.state.value.updated)

        ai.runs.clear()
        ai.stop = com.stashista.core.model.AiStop.Resting(Long.MAX_VALUE)
        r.runOn(ids)
        assertEquals(1, ai.runs.size)
        assertEquals(24, sites.http.requestCount) // the pages are still read
    }

    @Test
    fun aiIsAskedOnlyWhenTheRulesFoundNoPriceAndAiIsReady() = runTest {
        val id = product("/a")
        val ai = FakeAiJobs()
        ai.answers[id] = AiAnswer(price = "₹899", priceApprox = true)
        repeat(2) { sites.http.enqueue(page(noPrice)) }
        sites.http.enqueue(page(priced))
        val r = refresher(ai)

        r.runOn(listOf(id)) // AI is not ready: no call
        assertTrue(ai.runs.isEmpty())
        assertNull(repo.get(id)!!.price)

        ai.ready.value = true
        r.runOn(listOf(id))
        assertEquals(listOf(AiJob.PRICE), ai.runs.map { it.first })
        assertEquals("₹899", repo.get(id)!!.price)
        assertTrue(repo.get(id)!!.priceApprox) // an AI value is marked "~"

        r.runOn(listOf(id)) // the page now has a price: no more AI, and the mark goes
        assertEquals(1, ai.runs.size)
        assertEquals("₹1,299", repo.get(id)!!.price)
        assertFalse(repo.get(id)!!.priceApprox)
    }
}
