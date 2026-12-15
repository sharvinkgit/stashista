package com.stashista.core.data

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkMerge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** PLAN section 3, "Lost updates", and PARITY E10. */
@RunWith(RobolectricTestRunner::class)
class LostUpdateTest {

    @Test
    fun anEditMadeDuringAPausedSlowJobSurvivesTheJobsMutate_e10() = envTest { e ->
        val id = e.links.save(link("https://shop.example/1", category = LinkCategory.PRODUCT, folder = "Shopping/Products").copy(price = "₹10")).id
        val baseRead = CompletableDeferred<com.stashista.core.model.LinkItem>()
        val resume = CompletableDeferred<Unit>()

        // The slow job (page read, AI) starts from the row as it was, then waits.
        val job = async {
            val base = e.links.get(id)!!
            baseRead.complete(base)
            resume.await()
            val ours = base.copy(description = "scraped text", price = "₹12", faviconUrl = "https://shop.example/icon.png")
            e.links.mutate(id) { fresh -> LinkMerge.threeWay(base, ours, fresh) }
        }
        baseRead.await()

        // The user edits while the job is paused.
        e.links.setTitle(id, "My own title")
        e.links.setInCart(listOf(id), true)
        e.links.moveToFolder(listOf(id), "Wish List")
        e.links.addTag(listOf(id), "Gifts", com.stashista.core.model.TagSource.USER)
        resume.complete(Unit)
        val stored = job.await()!!

        assertEquals(stored, e.links.get(id))
        assertEquals("My own title", stored.title)
        assertTrue(stored.titleLocked)
        assertTrue(stored.inCart)
        assertEquals("Wish List", stored.folderPath)
        assertTrue(stored.userSorted)
        assertEquals(listOf("Gifts"), stored.tags.map { it.folderPath })
        // What nobody touched takes the job's value.
        assertEquals("scraped text", stored.description)
        assertEquals("₹12", stored.price)
        assertEquals("https://shop.example/icon.png", stored.faviconUrl)
    }

    @Test
    fun theJobsOwnChangeWinsWhereNobodyEdited_e10() = envTest { e ->
        val id = e.links.save(link("https://a.example/1")).id
        val base = e.links.get(id)!!
        val stored = e.links.mutate(id) { fresh -> LinkMerge.threeWay(base, base.copy(title = "Scraped", imageUrl = "https://a.example/i.png"), fresh) }!!
        assertEquals("Scraped", stored.title)
        assertEquals("https://a.example/i.png", stored.imageUrl)
    }

    @Test
    fun manyMutatesAtOnceLoseNoUpdate() = envTest { e ->
        val id = e.links.save(link("https://a.example/1").copy(description = "0")).id
        List(25) {
            async(Dispatchers.Default) { e.links.mutate(id) { fresh -> fresh.copy(description = (fresh.description.toInt() + 1).toString()) } }
        }.awaitAll()
        assertEquals("25", e.links.get(id)!!.description)
    }

    @Test
    fun lateWorkOnADeletedLinkFindsNothingAndNeverTouchesAnotherLink() = envTest { e ->
        val gone = e.links.save(link("https://a.example/1")).id
        e.links.delete(listOf(gone))
        val next = e.links.save(link("https://a.example/2")).id

        assertNull(e.links.mutate(gone) { it.copy(description = "late") })
        assertEquals("", e.links.get(next)!!.description)
        assertTrue(next > gone)
    }

    @Test
    fun aSmallEditDoesNotWriteOtherColumns() = envTest { e ->
        val id = e.links.save(link("https://shop.example/1", category = LinkCategory.PRODUCT)).id
        // A job changed the description a moment ago; a cart toggle that ran from an older screen must not undo it.
        e.links.mutate(id) { it.copy(description = "fresh from the job") }
        e.links.setInCart(listOf(id), true)
        assertEquals("fresh from the job", e.links.get(id)!!.description)
    }
}
