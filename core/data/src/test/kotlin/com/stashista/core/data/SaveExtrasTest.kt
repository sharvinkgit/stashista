package com.stashista.core.data

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SaveExtras
import com.stashista.core.model.shelf.TagNames
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the user chose while saving is applied in the transaction that saves the link. */
@RunWith(RobolectricTestRunner::class)
class SaveExtrasTest {
    private val url = "https://a.example/1"

    @Test
    fun aTagTappedWhileThePageIsReadIsOnTheLink() = envTest { e ->
        e.pending.add(url, null, null)
        assertTrue(e.pending.addExtras(url, SaveExtras(tags = listOf("Food"), brand = "Fab")))
        val row = e.pending.next(emptySet())!! // the worker starts reading the page
        assertTrue(e.pending.addExtras(url, SaveExtras(tags = listOf("food", "Trips"), creatorName = "Sam", price = "₹5", category = LinkCategory.PRODUCT)))
        assertEquals(listOf("Food", "Trips"), e.pending.observeAll().first().single().extras.tags)

        val id = e.links.save(link(url).copy(brand = "From page", price = "₹9", priceApprox = true), finishedPendingId = row.id).id
        val saved = e.links.get(id)!!
        assertEquals(listOf("Food", "Trips"), TagNames.of(saved).sorted())
        assertEquals(listOf("Sam", "₹5", "Fab"), listOf(saved.creatorName, saved.price, saved.brand))
        assertEquals(LinkCategory.PRODUCT, saved.category)
        assertEquals("Shopping/Products", saved.folderPath)
        assertTrue(saved.categoryLocked)
        assertFalse(saved.priceApprox)
        assertFalse("AI may still sort it", saved.userSorted)
        assertEquals("AUTO", e.folderOrigin(saved.tags.first().folderPath))
        assertEquals(0L, e.count("pending"))
        assertFalse(e.pending.addExtras(url, SaveExtras(tags = listOf("Late"))))
    }

    @Test
    fun choicesMadeAtTheSameTimeAreAllKept() = envTest { e ->
        e.pending.add(url, null, null)
        (1..20).map { n -> async { e.pending.addExtras(url, SaveExtras(tags = listOf("t$n"))) } }.awaitAll()
        assertEquals(20, e.pending.observeAll().first().single().extras.tags.size)
    }

    @Test
    fun savingAgainKeepsWhatTheUserTypedAndAddsTheNewTag() = envTest { e ->
        val id = e.links.save(link(url).copy(brand = "Typed", creatorName = "Sam", detail = "d", seenAt = 5, favourite = true)).id
        val row = e.pending.add(url, null, null)
        e.pending.addExtras(url, SaveExtras(tags = listOf("Food")))
        e.links.save(link(url).copy(brand = "Page", durationSec = 9), finishedPendingId = row)
        val saved = e.links.get(id)!!
        assertEquals(listOf("Typed", "Sam", "d", 5L, true, 9), listOf(saved.brand, saved.creatorName, saved.detail, saved.seenAt, saved.favourite, saved.durationSec))
        assertEquals(listOf("Food"), TagNames.of(saved))
    }

    @Test
    fun aDamagedChoiceNeverStopsTheSave() = envTest { e ->
        val row = e.pending.add(url, null, null)
        e.db.write("pending") { it.execSQL("UPDATE pending SET extras = '{broken'") }
        e.links.save(link(url), finishedPendingId = row)
        assertEquals(1L, e.count("links"))
        assertEquals(0L, e.count("pending"))
    }
}
