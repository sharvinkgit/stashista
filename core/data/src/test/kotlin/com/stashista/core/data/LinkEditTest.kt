package com.stashista.core.data

import com.stashista.core.model.Failure
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkEdit
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.LinkTag
import com.stashista.core.model.Outcome
import com.stashista.core.model.TagSource
import com.stashista.core.model.shelf.TagNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The Edit sheet, Favourite and Watched. */
@RunWith(RobolectricTestRunner::class)
class LinkEditTest {
    private fun LinkItem.asEdit() = LinkEdit(title, detail, creatorName, price, brand, TagNames.of(this).toSet())

    private suspend fun Env.edited(id: Long, change: (LinkEdit) -> LinkEdit): LinkItem {
        assertEquals(Outcome.Ok(Unit), links.edit(id, change(links.get(id)!!.asEdit())))
        return links.get(id)!!
    }

    @Test
    fun oneEditChangesEverything_andNothingWhenNothingChanged() = envTest { e ->
        val id = e.links.save(
            link("https://a.example/1", "Old", "Shopping/Products/Sarees", LinkCategory.PRODUCT)
                .copy(price = "₹9", originalPrice = "₹20", priceApprox = true, tags = listOf(LinkTag("Shopping/Gifts", TagSource.AI, 5))),
        ).id
        val before = e.links.get(id)!!
        assertEquals(before, e.edited(id) { it })
        assertEquals(before, e.edited(id) { it.copy(title = "  ") })

        val row = e.edited(id) { LinkEdit(" New ", "d", "Sam", "₹5", "Fab", setOf("gifts", "Summer")) }
        assertEquals(listOf("New", "d", "Sam", "₹5", "Fab"), listOf(row.title, row.detail, row.creatorName, row.price, row.brand))
        assertTrue(row.titleLocked && row.userSorted && row.updatedAt > before.updatedAt)
        assertFalse(row.priceApprox)
        assertEquals("the main folder was a tag that is off now", "Shopping/Products", row.folderPath)
        assertEquals(listOf("Gifts", "Summer"), TagNames.of(row).sorted())
        assertFalse("Shopping/Products/Sarees" in e.folderPaths())

        val cleared = e.edited(id) { it.copy(creatorName = " ", price = "", brand = null, tags = emptySet()) }
        assertEquals(listOf(null, null, null, null), listOf(cleared.creatorName, cleared.price, cleared.originalPrice, cleared.brand))
        assertEquals(emptyList<LinkTag>(), cleared.tags)
        assertEquals(Outcome.Failed(Failure.NOT_FOUND), e.links.edit(999, row.asEdit()))
    }

    @Test
    fun aCorrectedNumberAlsoChangesWhatIsDialled() = envTest { e ->
        fun phone(digits: String) = link("tel:$digits", "Plumber", "Phone numbers").copy(canonicalKey = "tel:$digits", kind = LinkKind.PHONE, detail = digits)
        val id = e.links.save(phone("9800000001")).id
        e.links.save(phone("9800000002"))

        val row = e.edited(id) { it.copy(detail = "+91 98000 00003") }
        assertEquals(listOf("tel:+919800000003", "tel:9800000003"), listOf(row.url, row.canonicalKey))
        val same = row.asEdit()
        assertEquals(Outcome.Failed(Failure.ALREADY_EXISTS), e.links.edit(id, same.copy(detail = "098000 00002", title = "x")))
        assertEquals(Outcome.Failed(Failure.INVALID_LINK), e.links.edit(id, same.copy(detail = "none")))
        assertEquals(row, e.links.get(id))
    }

    @Test
    fun favouriteCountsAsAnEditAndWatchedDoesNot() = envTest { e ->
        val id = e.links.save(link("https://a.example/1")).id
        val before = e.links.get(id)!!
        e.links.setSeen(listOf(id), 77)
        assertEquals(before.copy(seenAt = 77), e.links.get(id))
        e.links.setSeen(listOf(id), null)
        assertNull(e.links.get(id)!!.seenAt)
        e.links.setFavourite(listOf(id), true)
        val after = e.links.get(id)!!
        assertTrue(after.favourite && after.updatedAt > before.updatedAt)
    }
}
