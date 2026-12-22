package com.stashista.core.domain

import com.stashista.core.model.AiAnswer
import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.RangeSource
import com.stashista.core.model.SitePriceRange
import com.stashista.core.model.fake.FakeCreatorRepository
import com.stashista.core.model.fake.FakeSitePriceRepository
import kotlinx.coroutines.flow.first
import com.stashista.core.model.fake.FakeAiJobs
import com.stashista.core.model.fake.FakeAiStore
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PARITY C02, J03, J09b: what a queued answer may change (user decision 16 Dec 2026). */
class AiQueueApplyTest {
    private val env = SortEnv()
    private val store = FakeAiStore(env.now)
    private val ai = FakeAiJobs().also { it.ready.value = true }
    private val worker = AiQueueWorker(store, ai, env.links, env.folders, env.now)
    private val url = "https://blue.example/blue-widget-deluxe"

    private suspend fun queued(title: String = "blue.example", change: (LinkItem) -> LinkItem = { it }): Long {
        val id = env.add(url, title = title, change = { change(it.copy(domain = "blue.example")) })
        val l = env.row(id)
        store.enqueue(AiItem(id, l.canonicalKey, l.url, l.title, "", "text", LinkCategory.WEBSITE, listOf(l.folderPath)), AiJob.SORT)
        return id
    }

    private suspend fun answer(id: Long, a: AiAnswer): LinkItem {
        ai.answers[id] = a
        worker.drain()
        return env.row(id)
    }

    @Test
    fun productAnswerMovesAnUntouchedLinkToProducts() = runTest {
        val id = queued()
        val l = answer(id, AiAnswer(isProduct = true, folders = listOf("Shopping/Gadgets")))
        assertEquals(LinkCategory.PRODUCT, l.category)
        assertEquals("Shopping/Products", l.folderPath)
        assertEquals(listOf("Shopping/Gadgets"), env.tags(l))
    }

    @Test
    fun userSortedLinkIsNotChanged() = runTest {
        val id = queued { it.copy(userSorted = true, folderPath = "Mine") }
        val l = answer(id, AiAnswer(isProduct = true, title = "AI", price = "$5", folders = listOf("Shopping/Gadgets")))
        assertEquals(LinkCategory.WEBSITE, l.category)
        assertEquals("Mine", l.folderPath)
        assertNull(l.price)
        assertEquals("blue.example", l.title)
    }

    @Test
    fun editedLinkOnlyGetsFolders() = runTest {
        for (edit in listOf<(LinkItem) -> LinkItem>({ it.copy(categoryLocked = true) }, { it.copy(titleLocked = true) })) {
            val id = queued(change = edit)
            val l = answer(id, AiAnswer(isProduct = true, title = "AI", price = "$5", folders = listOf("Websites/Gadgets")))
            assertEquals(LinkCategory.WEBSITE, l.category)
            assertEquals("Websites", l.folderPath)
            assertEquals(listOf("Websites/Gadgets"), env.tags(l))
            assertNull(l.price)
        }
    }

    @Test
    fun aListingPageOrSocialLinkNeverBecomesAProduct() = runTest {
        val id = env.add("https://blue.example/", title = "blue.example")
        val l0 = env.row(id)
        store.enqueue(AiItem(id, l0.canonicalKey, l0.url, l0.title, "", "t", LinkCategory.WEBSITE, listOf("Websites")), AiJob.SORT)
        assertEquals(LinkCategory.WEBSITE, answer(id, AiAnswer(isProduct = true)).category)
    }

    @Test
    fun titleDescriptionAndPriceFillGapsOnly() = runTest {
        val id = queued()
        val l = answer(id, AiAnswer(isProduct = true, title = " Blue widget ", description = "A deluxe widget.", price = "$19.99", originalPrice = "$29.99"))
        assertEquals("Blue widget", l.title)
        assertEquals("A deluxe widget.", l.description)
        assertEquals("$19.99", l.price)
        assertEquals("$29.99", l.originalPrice)
    }

    @Test
    fun aPriceFromThePageStaysAndTheAiTitleBeatsThePageTitle() = runTest {
        val id = queued(title = "Real page title") { it.copy(price = "$10", category = LinkCategory.PRODUCT, folderPath = "Shopping/Products") }
        val l = answer(id, AiAnswer(isProduct = true, title = "AI title", price = "$99"))
        assertEquals("AI title", l.title)
        assertEquals("$10", l.price)
    }

    @Test
    fun aPriceIsOnlyKeptForProducts() = runTest {
        val id = queued()
        val l = answer(id, AiAnswer(isProduct = false, price = "$5"))
        assertNull(l.price)
        assertTrue(l.category == LinkCategory.WEBSITE)
    }

    /** The link changes while the AI is thinking: the answer is applied to the row as it is then. */
    private suspend fun answerWhile(id: Long, a: AiAnswer, during: (LinkItem) -> LinkItem): LinkItem {
        ai.answers[id] = a
        val racing = object : com.stashista.core.model.AiJobs by ai {
            override suspend fun run(job: AiJob, items: List<AiItem>, knownFolders: List<String>, fresh: Boolean): com.stashista.core.model.AiBatch {
                env.links.mutate(id, during)
                return ai.run(job, items, knownFolders, fresh)
            }
        }
        AiQueueWorker(store, racing, env.links, env.folders, env.now).drain()
        return env.row(id)
    }

    @Test
    fun aLinkSortedWhileTheAiWasThinkingIsNotChanged() = runTest {
        val id = queued()
        val l = answerWhile(id, AiAnswer(isProduct = true, title = "AI", price = "$5")) { it.copy(userSorted = true, folderPath = "Mine") }
        assertEquals(LinkCategory.WEBSITE, l.category)
        assertEquals("Mine", l.folderPath)
        assertNull(l.price)
    }

    @Test
    fun aTitleEditedWhileTheAiWasThinkingStays() = runTest {
        val id = queued()
        val l = answerWhile(id, AiAnswer(isProduct = true, title = "AI")) { it.copy(title = "Mine", titleLocked = true) }
        assertEquals("Mine", l.title)
        assertEquals(LinkCategory.WEBSITE, l.category)
    }

    @Test
    fun theAiTitleBeatsThePageTitleButNotTheUsersSharedTitleOrALaterChange() = runTest {
        // page title (not a placeholder), no user title: the AI title wins (v1.2 order: user, AI, page)
        val page = queued(title = "Real page title")
        assertEquals("AI one", answer(page, AiAnswer(title = "AI one")).title)
        // the title came from the user's share: it stays
        val id = env.add(url, title = "My shared title", change = { it.copy(domain = "blue.example") })
        val l0 = env.row(id)
        store.enqueue(AiItem(id, l0.canonicalKey, l0.url, l0.title, "", "text", LinkCategory.WEBSITE, listOf("Websites"), userTitle = true), AiJob.SORT)
        assertEquals("My shared title", answer(id, AiAnswer(title = "AI two")).title)
    }

    @Test
    fun aTitleChangedAfterQueueingWithoutLockingStaysWhenItIsNotAGap() = runTest {
        val id = queued(title = "Real page title")
        val l = answerWhile(id, AiAnswer(title = "AI")) { it.copy(title = "Refreshed page title") }
        assertEquals("Refreshed page title", l.title)
    }

    private val sitePrices = FakeSitePriceRepository()
    private val creators = FakeCreatorRepository(env.links)
    private fun extrasWorker() = AiQueueWorker(store, ai, env.links, env.folders, env.now, sitePrices = sitePrices, creators = creators)

    private suspend fun queuedAs(
        address: String, category: LinkCategory, change: (LinkItem) -> LinkItem = { it },
    ): Long {
        val id = env.add(address, category = category, change = change)
        val l = env.row(id)
        store.enqueue(
            AiItem(id, l.canonicalKey, l.url, l.title, "", "text", category, listOf(l.folderPath), wantsShopRange = true, wantsCreator = true),
            AiJob.SORT,
        )
        return id
    }

    private val shopAnswer = AiAnswer(shopMin = 10.0, shopMax = 90.0, shopCurrency = "INR", creatorHandle = "chef.ana", creatorName = "Ana")

    @Test
    fun theRangeIsStoredAsApproximateAndAShopsOwnRangeIsKept() = runTest {
        val own = SitePriceRange("own.example", 1.0, 2.0, "$", RangeSource.SHOPIFY, false, 1)
        sitePrices.put(own)
        for (domain in listOf("new.example", "own.example", "new2.example")) {
            val id = queuedAs("https://$domain/item", LinkCategory.PRODUCT) { it.copy(domain = domain) }
            ai.answers[id] = if (domain == "new2.example") shopAnswer.copy(shopMin = 100.0) else shopAnswer // min above max
        }
        extrasWorker().drain()
        val stored = sitePrices.observeAll().first()
        val range = stored.getValue("new.example")
        assertEquals(listOf<Any?>(10.0, 90.0, RangeSource.AI, true), listOf(range.min, range.max, range.source, range.approximate))
        assertEquals(own, stored["own.example"])
        assertNull(stored["new2.example"])
        assertTrue(ai.runs.single().second.single { "own.example" in it.url }.wantsShopRange.not())
    }

    @Test
    fun atMostTenShopsADayAreAsked() = runTest {
        repeat(11) { n -> queuedAs("https://s$n.example/item", LinkCategory.PRODUCT) { it.copy(domain = "s$n.example") } }
        extrasWorker().drain()
        assertEquals(10, ai.runs.first().second.count { it.wantsShopRange })
    }

    @Test
    fun aCreatorIsOnlyFilledWhereNoneIsSetAndTheHandleFitsThePlatform() = runTest {
        val plain = queuedAs("https://www.instagram.com/reel/abc/", LinkCategory.SOCIAL)
        val typed = queuedAs("https://www.instagram.com/reel/def/", LinkCategory.SOCIAL) { it.copy(creatorName = "Mine") }
        val tooLong = queuedAs("https://x.com/i/status/1", LinkCategory.SOCIAL)
        ai.answers[plain] = shopAnswer
        ai.answers[typed] = shopAnswer
        ai.answers[tooLong] = shopAnswer.copy(creatorHandle = "a".repeat(30))
        extrasWorker().drain()
        assertEquals("instagram:chef.ana", env.row(plain).creatorId)
        assertEquals("Ana", creators.get("instagram:chef.ana")?.displayName)
        assertNull(env.row(typed).creatorId)
        assertNull(env.row(tooLong).creatorId)
        assertTrue(sitePrices.observeAll().first().isEmpty()) // a social link has no shop
    }

    @Test
    fun wakingTheQueueMakesRowsWaitingForSixHoursDue() = runTest {
        val id = queued()
        store.retryAfter(listOf(id), AiJob.SORT, env.time + 6 * 3_600_000L, false)
        assertTrue(store.nextBatch(AiJob.SORT, 5, env.time).isEmpty())
        store.wake(AiJob.SORT, env.time)
        assertEquals(1, store.nextBatch(AiJob.SORT, 5, env.time).size)
    }
}
