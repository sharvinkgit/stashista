package com.stashista.core.data

import app.cash.turbine.test
import app.cash.turbine.testIn
import app.cash.turbine.turbineScope
import com.stashista.core.model.AiItem
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkTag
import com.stashista.core.model.Outcome
import com.stashista.core.model.TagSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LinkRepositoryTest {

    @Test
    fun saveInsertsThenUpdatesTheSameLink_e09() = envTest { e ->
        val first = e.links.save(link("https://a.example/1", folder = "Websites/a.com"))
        assertTrue(first.isNew)

        // The user works on it, then the same address is saved again.
        e.links.setTitle(first.id, "Mine")
        e.links.setInCart(listOf(first.id), true)
        e.links.moveToFolder(listOf(first.id), "Reading List")
        val again = e.links.save(
            link("https://a.example/1", title = "Scraped", folder = "Websites/other.com", created = 999)
                .copy(tags = listOf(LinkTag("Websites/tagged.com", TagSource.RULE, 5))),
        )

        assertEquals(first.id, again.id)
        assertFalse(again.isNew)
        val row = e.links.get(first.id)!!
        assertEquals("Mine", row.title)
        assertTrue(row.titleLocked)
        assertTrue(row.inCart)
        assertEquals(1_000L, row.createdAt)
        assertEquals("Reading List", row.folderPath) // user-sorted: the folder stays
        assertEquals(listOf("Websites/tagged.com"), row.tags.map { it.folderPath }) // tags are only added
        assertEquals(1L, e.count("links"))
    }

    @Test
    fun saveKeepsALockedTypeButSocialLeavesIt_c06() = envTest { e ->
        val id = e.links.save(link("https://shop.example/p")).id
        e.links.setCategory(listOf(id), LinkCategory.PRODUCT)
        e.links.save(link("https://shop.example/p", category = LinkCategory.WEBSITE))
        assertEquals(LinkCategory.PRODUCT, e.links.get(id)!!.category)

        e.links.save(link("https://shop.example/p", category = LinkCategory.SOCIAL).copy(socialApp = "Instagram", folderPath = "Social/Instagram"))
        val row = e.links.get(id)!!
        assertEquals(LinkCategory.SOCIAL, row.category)
        assertEquals("Social/Instagram", row.folderPath)
    }

    @Test
    fun saveDeletesTheQueueRowAndQueuesAiInTheSameTransaction() = envTest { e ->
        val pendingId = e.pending.add("https://a.example/1", null, null)
        val ai = AiItem(0, "key:https://a.example/1", "https://a.example/1", "T", "D", "text", LinkCategory.WEBSITE, listOf("Websites"))

        val saved = e.links.save(link("https://a.example/1"), finishedPendingId = pendingId, forAi = ai)

        assertEquals(0L, e.count("pending"))
        val queued = e.db.read { d ->
            d.rawQuery("SELECT link_id, job, input FROM ai_queue", null).use { it.moveToFirst(); Triple(it.getLong(0), it.getString(1), it.getString(2)) }
        }
        assertEquals(saved.id, queued.first)
        assertEquals("SORT", queued.second)
        assertEquals(ai.copy(linkId = saved.id), AiQueueCodec.decode(queued.third))
    }

    @Test
    fun aRejectedSaveLeavesTheQueueRowAndNoLink() = envTest { e ->
        val pendingId = e.pending.add("https://a.example/1", null, null)
        // A link without a key is refused before anything is written (rollback itself: TransactionTest).
        assertFailsWith<IllegalArgumentException> { e.links.save(link("https://a.example/1").copy(canonicalKey = ""), pendingId) }
        assertEquals(1L, e.count("pending"))
        assertEquals(0L, e.count("links"))
    }

    @Test
    fun saveFallsBackToTheCategoryDefaultFolder() = envTest { e ->
        val id = e.links.save(link("https://shop.example/p", folder = "", category = LinkCategory.PRODUCT)).id
        assertEquals("Shopping/Products", e.links.get(id)!!.folderPath)
        assertTrue("Shopping/Products" in e.folderPaths())
    }

    @Test
    fun movingSetsUserSortedMakesTheFolderUserAndDropsTheEqualTag_e04_e11() = envTest { e ->
        val id = e.links.save(link("https://a.example/1", folder = "Websites/a.com")).id
        e.links.addTag(listOf(id), "Websites/b.com", TagSource.AI)
        val before = e.links.get(id)!!

        val result = e.links.moveToFolder(listOf(id), "Websites/b.com")

        assertEquals(Outcome.Ok("Websites/b.com"), result)
        val row = e.links.get(id)!!
        assertEquals("Websites/b.com", row.folderPath)
        assertTrue(row.userSorted)
        assertTrue(row.tags.isEmpty())
        assertTrue(row.updatedAt > before.updatedAt)
        assertEquals("USER", e.folderOrigin("Websites/b.com"))
        assertFalse("Websites/a.com" in e.folderPaths()) // emptied AUTO folder is gone, in the same transaction
    }

    @Test
    fun movingToAnEmptyNameFails() = envTest { e ->
        val id = e.links.save(link("https://a.example/1")).id
        assertEquals(Outcome.Failed(Failure.EMPTY_NAME), e.links.moveToFolder(listOf(id), "  "))
    }

    @Test
    fun aTitleEditLocksTheTitleAndBlankIsIgnored_e05() = envTest { e ->
        val id = e.links.save(link("https://a.example/1")).id
        e.links.setTitle(id, "   ")
        assertFalse(e.links.get(id)!!.titleLocked)
        e.links.setTitle(id, "  New title ")
        val row = e.links.get(id)!!
        assertEquals("New title", row.title)
        assertTrue(row.titleLocked)
    }

    @Test
    fun aHandAddedTagSetsUserSortedButNotUpdatedAt_e06_e11() = envTest { e ->
        val id = e.links.save(link("https://a.example/1", folder = "Websites/a.com")).id
        val before = e.links.get(id)!!

        assertEquals(Outcome.Ok("Reading"), e.links.addTag(listOf(id), "reading", TagSource.USER))
        val row = e.links.get(id)!!
        assertEquals(listOf("Reading"), row.tags.map { it.folderPath })
        assertTrue(row.userSorted)
        assertEquals(before.updatedAt, row.updatedAt)

        // A tag equal to the main folder is not stored, and its new AUTO folder is cleaned up.
        e.links.addTag(listOf(id), "Websites/a.com", TagSource.AI)
        e.links.addTag(listOf(id), "Websites/c.com", TagSource.AI)
        e.links.removeTag(listOf(id), "Websites/c.com")
        assertEquals(listOf("Reading"), e.links.get(id)!!.tags.map { it.folderPath })
        assertFalse("Websites/c.com" in e.folderPaths())
        assertEquals("USER", e.folderOrigin("Reading"))
        assertEquals(Outcome.Failed(Failure.EMPTY_NAME), e.links.addTag(listOf(id), " ", TagSource.USER))
    }

    @Test
    fun anAiTagDoesNotMakeTheLinkUserSorted_e06() = envTest { e ->
        val id = e.links.save(link("https://a.example/1")).id
        e.links.addTag(listOf(id), "Reading", TagSource.AI)
        assertFalse(e.links.get(id)!!.userSorted)
    }

    @Test
    fun changingTheTypeLocksItAndLeavesCartAndOrders_c06_e08() = envTest { e ->
        val cart = e.links.save(link("https://shop.example/1", category = LinkCategory.PRODUCT)).id
        val order = e.links.save(link("https://shop.example/2", category = LinkCategory.PRODUCT)).id
        e.links.setInCart(listOf(cart), true)
        e.links.markOrdered(listOf(order))

        e.links.setCategory(listOf(cart, order), LinkCategory.WEBSITE)

        for (id in listOf(cart, order)) {
            val row = e.links.get(id)!!
            assertEquals(LinkCategory.WEBSITE, row.category)
            assertTrue(row.categoryLocked && row.userSorted)
            assertFalse(row.inCart || row.isOrder)
            assertNull(row.orderedAt)
        }
    }

    @Test
    fun aSocialLinkOrAPictureNeverBecomesAProduct_c06() = envTest { e ->
        val social = e.links.save(link("https://i.example/1", category = LinkCategory.SOCIAL).copy(socialApp = "Instagram", folderPath = "Social/Instagram")).id
        val picture = e.links.save(link("https://i.example/2.jpg").copy(isImage = true)).id
        val page = e.links.save(link("https://i.example/3")).id

        e.links.setCategory(listOf(social, picture, page), LinkCategory.PRODUCT)

        assertEquals(LinkCategory.SOCIAL, e.links.get(social)!!.category)
        assertEquals(LinkCategory.WEBSITE, e.links.get(picture)!!.category)
        assertEquals(LinkCategory.PRODUCT, e.links.get(page)!!.category)
    }

    @Test
    fun cartAndOrderEditsSetUpdatedAt_e11() = envTest { e ->
        val id = e.links.save(link("https://shop.example/1", category = LinkCategory.PRODUCT)).id
        var last = e.links.get(id)!!.updatedAt

        e.links.setInCart(listOf(id), true)
        assertTrue(e.links.get(id)!!.inCart)
        assertTrue(e.links.get(id)!!.updatedAt > last)
        last = e.links.get(id)!!.updatedAt

        e.links.markOrdered(listOf(id))
        val ordered = e.links.get(id)!!
        assertTrue(ordered.isOrder && !ordered.inCart)
        assertNotNull(ordered.orderedAt)
        assertTrue(ordered.updatedAt > last)

        e.links.unmarkOrdered(listOf(id))
        val back = e.links.get(id)!!
        assertFalse(back.isOrder)
        assertNull(back.orderedAt)
        assertTrue(back.updatedAt > ordered.updatedAt)
    }

    @Test
    fun deleteAnnouncesTheKeysAfterTheCommitAndCleansUp_b09() = envTest { e ->
        val id = e.links.save(link("https://a.example/1", folder = "Websites/a.com")).id
        val other = e.links.save(link("https://a.example/2", folder = "Websites/b.com")).id

        e.links.deletedKeys.test {
            e.links.delete(listOf(id))
            assertEquals(setOf("key:https://a.example/1"), awaitItem())
            // At the time of the message the row is already gone.
            assertNull(e.links.get(id))
            cancelAndIgnoreRemainingEvents()
        }
        assertNotNull(e.links.get(other))
        assertFalse("Websites/a.com" in e.folderPaths())
        assertNull(e.links.findByKey("key:https://a.example/1"))
    }

    @Test
    fun idsAreNeverReused() = envTest { e ->
        val first = e.links.save(link("https://a.example/1")).id
        e.links.delete(listOf(first))
        val second = e.links.save(link("https://a.example/2")).id
        assertTrue(second > first)
        assertNull(e.links.get(first))
    }

    @Test
    fun addNewSkipsKnownKeysInOneTransaction() = envTest { e ->
        val known = e.links.save(link("https://a.example/1")).id
        val result = e.links.addNew(
            listOf(link("https://a.example/1"), link("https://a.example/2"), link("https://a.example/2"), link("https://a.example/3")),
        )
        assertEquals(2, result.added)
        assertEquals(2, result.alreadySaved)
        assertEquals(3, result.linkIds.size)
        assertTrue(known in result.linkIds)
        assertEquals(3L, e.count("links"))
    }

    @Test
    fun readsByIdKeyUrlAndAllKeys() = envTest { e ->
        val id = e.links.save(link("https://a.example/1")).id
        assertEquals(id, e.links.findByKey("key:https://a.example/1")!!.id)
        assertEquals(id, e.links.findByUrl("https://a.example/1")!!.id)
        assertEquals(mapOf("key:https://a.example/1" to id), e.links.keys())
        assertNull(e.links.get(id + 1))
    }

    @Test
    fun unsortedIdsSkipSortedAndPlacedLinksAndFilterByFolder() = envTest { e ->
        val fresh = e.links.save(link("https://a.example/1", folder = "Websites/a.com")).id
        val sortedByAi = e.links.save(link("https://a.example/2", folder = "Websites/a.com").copy(aiSortedAt = 5)).id
        val placed = e.links.save(link("https://a.example/3", folder = "Websites/a.com")).id
        e.links.moveToFolder(listOf(placed), "Reading")
        val elsewhere = e.links.save(link("https://a.example/4", folder = "Websites/b.com")).id

        assertEquals(setOf(fresh, elsewhere), e.links.unsortedIds().toSet())
        assertEquals(listOf(fresh), e.links.unsortedIds("Websites/a.com"))
        assertTrue(sortedByAi !in e.links.unsortedIds())
    }

    @Test
    fun observeAllIsNewestFirstAndSharedByAllListeners() = envTest { e ->
        turbineScope {
            val one = e.links.observeAll().testIn(backgroundScope)
            val two = e.links.observeAll().testIn(backgroundScope)
            assertTrue(one.awaitItem().isEmpty())
            assertTrue(two.awaitItem().isEmpty())
            e.links.save(link("https://a.example/1", created = 1))
            e.links.save(link("https://a.example/2", created = 2))
            var a = one.awaitItem()
            while (a.size < 2) a = one.awaitItem()
            var b = two.awaitItem()
            while (b.size < 2) b = two.awaitItem()
            assertEquals(listOf("https://a.example/2", "https://a.example/1"), a.map { it.url })
            assertSame("one query result is shared", a, b)
            one.cancel()
            two.cancel()
        }
    }

    @Test
    fun theOtherListsAreFilteredFromTheSharedList() = envTest { e ->
        val product = e.links.save(link("https://shop.example/1", category = LinkCategory.PRODUCT)).id
        val ordered = e.links.save(link("https://shop.example/2", category = LinkCategory.PRODUCT)).id
        val page = e.links.save(link("https://a.example/1").copy(creatorId = "c1")).id
        e.links.setInCart(listOf(product), true)
        e.links.markOrdered(listOf(ordered))

        e.links.observeProducts().test { assertEquals(listOf(product), awaitItem().map { it.id }); cancelAndIgnoreRemainingEvents() }
        e.links.observeNonProducts().test { assertEquals(listOf(page), awaitItem().map { it.id }); cancelAndIgnoreRemainingEvents() }
        e.links.observeCart().test { assertEquals(listOf(product), awaitItem().map { it.id }); cancelAndIgnoreRemainingEvents() }
        e.links.observeOrders().test { assertEquals(listOf(ordered), awaitItem().map { it.id }); cancelAndIgnoreRemainingEvents() }
        e.links.observeByCreators(setOf("c1")).test { assertEquals(listOf(page), awaitItem().map { it.id }); cancelAndIgnoreRemainingEvents() }
    }

    @Test
    fun observeByFolderFindsMainFolderTagsAndSubfolders() = envTest { e ->
        val main = e.links.save(link("https://a.example/1", folder = "Reading/Books")).id
        val tagged = e.links.save(link("https://a.example/2", folder = "Websites/a.com")).id
        e.links.addTag(listOf(tagged), "Reading", TagSource.USER)
        e.links.save(link("https://a.example/3", folder = "Readings"))

        e.links.observeByFolder("Reading").test {
            assertEquals(setOf(main, tagged), awaitItem().map { it.id }.toSet())
            cancelAndIgnoreRemainingEvents()
        }
        e.links.observeByFolder("Reading", withSubfolders = false).test {
            assertEquals(setOf(tagged), awaitItem().map { it.id }.toSet())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun mutateReturnsNullForAGoneLinkAndTheRowWhenNothingChanges() = envTest { e ->
        val id = e.links.save(link("https://a.example/1")).id
        val before = e.links.get(id)!!
        assertEquals(before, e.links.mutate(id) { null })
        assertEquals(before, e.links.mutate(id) { it })
        e.links.delete(listOf(id))
        assertNull(e.links.mutate(id) { it.copy(description = "x") })
    }

    @Test
    fun mutateWritesTheChangeAndNeverTheAddressOrKey() = envTest { e ->
        val id = e.links.save(link("https://a.example/1", folder = "Websites/a.com")).id
        val stored = e.links.mutate(id) {
            it.copy(url = "https://evil.example", canonicalKey = "other", description = "d", folderPath = "Websites/b.com", price = "₹5")
        }!!
        assertEquals("https://a.example/1", stored.url)
        assertEquals("key:https://a.example/1", stored.canonicalKey)
        assertEquals("d", stored.description)
        assertEquals("Websites/b.com", stored.folderPath)
        assertEquals(stored, e.links.get(id))
        assertFalse("Websites/a.com" in e.folderPaths())
    }
}
