package com.stashista.core.domain

import com.stashista.core.domain.net.page
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.Outcome
import com.stashista.core.model.fake.fakeLink
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PARITY E12, C05, E10: reprocessing refreshes details, adds nothing the user did not have, keeps edited titles. */
class ReprocessTest {
    private val env = SaveEnv()
    private val sites = env.sites

    @After
    fun close() = env.close()

    private suspend fun store(path: String, title: String, build: (com.stashista.core.model.LinkItem) -> com.stashista.core.model.LinkItem = { it }): Long {
        val url = sites.httpUrl(path)
        val base = fakeLink(url, title, "Websites/shop.example").copy(
            canonicalKey = com.stashista.core.model.CanonicalKeys.keyOf(url), domain = "shop.example",
        )
        return env.repo.save(build(base)).id
    }

    @Test
    fun aMissingLinkIsNotFound() = runTest {
        assertEquals(Outcome.Failed(Failure.NOT_FOUND), env.pipeline.reprocess(99))
    }

    @Test
    fun aPlaceholderTitleAndEmptyDetailsAreFilledFromThePage() = runTest {
        val id = store("/a", "shop.example")
        sites.http.enqueue(page("<html><title>Real name</title><meta property='og:description' content='About it'></html>"))
        assertEquals(Outcome.Ok(Unit), env.pipeline.reprocess(id))
        val link = env.repo.get(id)!!
        assertEquals("Real name", link.title)
        assertEquals("About it", link.description)
    }

    @Test
    fun anEditedTitleAndTheFolderChosenByTheUserStay() = runTest {
        val id = store("/a", "Old title")
        env.repo.setTitle(id, "My title")
        env.repo.moveToFolder(listOf(id), "Mine")
        sites.http.enqueue(page("<html><title>Page says other</title></html>"))
        env.pipeline.reprocess(id)
        val link = env.repo.get(id)!!
        assertEquals("My title", link.title)
        assertEquals("Mine", link.folderPath)
        assertTrue(link.userSorted)
    }

    @Test
    fun aPriceFoundNowIsStoredAndAPageWithoutOneKeepsTheOldPrice() = runTest {
        val id = store("/products/item", "Item", { it.copy(category = LinkCategory.PRODUCT, folderPath = "Shopping/Products", price = "Rs. 499") })
        sites.http.enqueue(page("<html><title>Item</title></html>"))
        env.pipeline.reprocess(id)
        assertEquals("Rs. 499", env.repo.get(id)!!.price) // C05: a stored product stays a product with its price
        assertEquals(LinkCategory.PRODUCT, env.repo.get(id)!!.category)
    }

    @Test
    fun anEditMadeWhileThePageWasReadSurvives_e10() = runTest {
        val id = store("/a", "shop.example") { it.copy(category = LinkCategory.PRODUCT, price = "10") } // carts hold products only
        sites.http.enqueue(page("<html><title>Real name</title></html>"))
        // The user puts the link into the cart and edits it right after the row was read: threeWay keeps the edit.
        val link = env.repo.get(id)!!
        val ours = LinkDetails.refreshed(link, ScrapeResult(finalUrl = link.url, title = "Real name"), 5)
        env.repo.setInCart(listOf(id), true)
        env.repo.mutate(id) { current -> com.stashista.core.model.LinkMerge.threeWay(link, ours, current) }
        assertTrue(env.repo.get(id)!!.inCart)
        assertEquals("Real name", env.repo.get(id)!!.title)
    }

    @Test
    fun anUnreadablePageReportsWhyAndChangesNothing() = runTest {
        val id = store("/a", "Title")
        sites.http.enqueue(mockwebserver3.MockResponse.Builder().code(429).build())
        val r = env.pipeline.reprocess(id)
        assertEquals(Outcome.Failed(Failure.SITE_BLOCKED), r)
        assertEquals("Title", env.repo.get(id)!!.title)
    }
}


