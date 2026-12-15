package com.stashista.core.data

import app.cash.turbine.test
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkTag
import com.stashista.core.model.TagSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** PARITY B11 and B12: rekey merges two rows that end up with one key. */
@RunWith(RobolectricTestRunner::class)
class MergeDuplicatesTest {

    private suspend fun Env.profile(name: String): Long = db.write("my_profiles") { d ->
        d.execSQL("INSERT INTO my_profiles(share_id,name,created_at) VALUES(?,?,1)", arrayOf(name, name))
        d.rawQuery("SELECT last_insert_rowid()", null).use { it.moveToFirst(); it.getLong(0) }
    }

    private suspend fun Env.inProfile(profile: Long, link: Long) =
        db.write("my_profile_links") { it.execSQL("INSERT INTO my_profile_links(profile_id,link_id,added_at) VALUES(?,?,1)", arrayOf<Any>(profile, link)) }

    private suspend fun Env.queueAi(link: Long) = db.write("ai_queue") {
        it.execSQL("INSERT INTO ai_queue(link_id,job,input,added_at) VALUES(?,'SORT','{}',1)", arrayOf<Any>(link))
    }

    private suspend fun Env.profileLinkIds() = db.read { d ->
        d.rawQuery("SELECT link_id FROM my_profile_links ORDER BY link_id", null).use { c -> generateSequence { if (c.moveToNext()) c.getLong(0) else null }.toList() }
    }

    private suspend fun Env.queuedIds() = db.read { d ->
        d.rawQuery("SELECT link_id FROM ai_queue ORDER BY link_id", null).use { c -> generateSequence { if (c.moveToNext()) c.getLong(0) else null }.toList() }
    }

    @Test
    fun theOldestRowKeepsCartOrderPriceTagsLockedTitleProductTypeProfileAndQueue_b11() = envTest { e ->
        val old = e.links.save(link("https://shop.example/old", created = 1_000, folder = "Websites/shop.example")).id
        val copy = e.links.save(
            link("https://shop.example/copy", title = "Plain title", created = 2_000, folder = "Shopping/Products", category = LinkCategory.PRODUCT)
                .copy(price = "₹1,299", originalPrice = "₹1,999", tags = listOf(LinkTag("Wish List", TagSource.USER, 7))),
        ).id
        e.links.setTitle(copy, "My name for it")
        e.links.setInCart(listOf(copy), true)
        val profile = e.profile("p")
        e.inProfile(profile, copy)
        e.queueAi(copy)

        e.links.deletedKeys.test {
            // The old row learns that its real address is the copy's: both now have one key.
            assertEquals(old, e.links.rekey(old, "https://shop.example/copy", "key:https://shop.example/copy"))

            val kept = e.links.get(old)!!
            assertNull(e.links.get(copy))
            assertEquals("https://shop.example/copy", kept.url)
            assertEquals("key:https://shop.example/copy", kept.canonicalKey)
            assertEquals(1_000L, kept.createdAt)
            assertEquals(LinkCategory.PRODUCT, kept.category)
            assertEquals("₹1,299", kept.price)
            assertEquals("₹1,999", kept.originalPrice)
            assertTrue(kept.inCart)
            assertEquals("My name for it", kept.title)
            assertTrue(kept.titleLocked)
            val tagPaths = kept.tags.map { it.folderPath }.toSet()
            assertTrue("Wish List" in tagPaths)
            assertTrue("Shopping/Products" in tagPaths) // the folder of the copy is not lost
            assertEquals(listOf(old), e.profileLinkIds())
            assertEquals(listOf(old), e.queuedIds())
            // The key the old row gave up is free again.
            assertEquals(setOf("key:https://shop.example/old"), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun anOrderSurvivesAndTheNewerRowMovesOntoTheOlderOne_b11() = envTest { e ->
        val old = e.links.save(link("https://shop.example/a", created = 1_000, category = LinkCategory.PRODUCT, folder = "Shopping/Products")).id
        val newer = e.links.save(link("https://shop.example/b", created = 2_000, category = LinkCategory.PRODUCT, folder = "Shopping/Products")).id
        e.links.markOrdered(listOf(newer))
        val ordered = e.links.get(newer)!!

        e.links.deletedKeys.test {
            // The newer row is the one being re-keyed onto the key of the older one.
            assertEquals(old, e.links.rekey(newer, "https://shop.example/a", "key:https://shop.example/a"))
            assertEquals(setOf("key:https://shop.example/b"), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }

        val kept = e.links.get(old)!!
        assertTrue(kept.isOrder)
        assertEquals(ordered.orderedAt, kept.orderedAt)
        assertFalse(kept.inCart)
        assertNull(e.links.get(newer))
        assertEquals(1L, e.count("links"))
    }

    @Test
    fun bothRowsInTheSameProfileOrQueueLeaveOneRow_b11() = envTest { e ->
        val a = e.links.save(link("https://a.example/a", created = 1_000)).id
        val b = e.links.save(link("https://a.example/b", created = 2_000)).id
        val profile = e.profile("p")
        e.inProfile(profile, a)
        e.inProfile(profile, b)
        e.queueAi(a)
        e.queueAi(b)

        e.links.rekey(b, "https://a.example/a", "key:https://a.example/a")

        assertEquals(listOf(a), e.profileLinkIds())
        assertEquals(listOf(a), e.queuedIds())
    }

    @Test
    fun aRowThatMatchesByAddressAndAnotherByKeyAreMergedAllTogether_b11() = envTest { e ->
        val target = e.links.save(link("https://a.example/t", created = 3_000)).id
        val byUrl = e.links.save(link("https://a.example/u", created = 1_000)).id
        val byKey = e.links.save(link("https://a.example/k", created = 2_000)).id

        // New address belongs to one row, new key to another.
        val kept = e.links.rekey(target, "https://a.example/u", "key:https://a.example/k")

        assertEquals(byUrl, kept)
        assertEquals(1L, e.count("links"))
        val row = e.links.get(byUrl)!!
        assertEquals("https://a.example/u", row.url)
        assertEquals("key:https://a.example/k", row.canonicalKey)
        assertNull(e.links.get(byKey))
        assertNull(e.links.get(target))
    }

    @Test
    fun rekeyWithoutAClashJustChangesAddressAndKeyAndFreesTheOldKey() = envTest { e ->
        val id = e.links.save(link("https://a.example/short")).id
        val profile = e.profile("p")
        e.inProfile(profile, id)

        e.links.deletedKeys.test {
            assertEquals(id, e.links.rekey(id, "https://a.example/long", "key:long"))
            assertEquals(setOf("key:https://a.example/short"), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        val row = e.links.get(id)!!
        assertEquals("https://a.example/long", row.url)
        assertEquals("key:long", row.canonicalKey)
        assertEquals(listOf(id), e.profileLinkIds())
        assertNull(e.links.rekey(id + 99, "https://x.example", "key:x"))
    }

    @Test
    fun rekeyToTheSameAddressAndKeyChangesNothing() = envTest { e ->
        val id = e.links.save(link("https://a.example/1")).id
        val before = e.links.get(id)!!
        assertEquals(id, e.links.rekey(id, before.url, before.canonicalKey))
        assertEquals(before, e.links.get(id))
    }
}
