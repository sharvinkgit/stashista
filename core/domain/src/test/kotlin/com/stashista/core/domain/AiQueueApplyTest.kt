package com.stashista.core.domain

import com.stashista.core.model.AiAnswer
import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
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
    fun anExistingTitleAndPageOrUserPriceStay() = runTest {
        val id = queued(title = "Real page title") { it.copy(price = "$10", category = LinkCategory.PRODUCT, folderPath = "Shopping/Products") }
        val l = answer(id, AiAnswer(isProduct = true, title = "AI title", price = "$99"))
        assertEquals("Real page title", l.title)
        assertEquals("$10", l.price)
    }

    @Test
    fun aPriceIsOnlyKeptForProducts() = runTest {
        val id = queued()
        val l = answer(id, AiAnswer(isProduct = false, price = "$5"))
        assertNull(l.price)
        assertTrue(l.category == LinkCategory.WEBSITE)
    }
}
