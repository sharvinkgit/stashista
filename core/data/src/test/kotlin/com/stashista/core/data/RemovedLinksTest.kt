package com.stashista.core.data

import android.net.Uri
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderDeleteMode
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.LinkTag
import com.stashista.core.model.Outcome
import com.stashista.core.model.RemovedLink
import com.stashista.core.model.TagSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.io.InputStream

/** "Recently removed" (REDESIGN 5.1): nothing is lost by Remove and Bring back, and nothing is left after emptying it. */
@RunWith(RobolectricTestRunner::class)
class RemovedLinksTest {

    private val full = LinkItem(
        url = "https://shop.example/1", canonicalKey = "shop.example/1", title = "Blue \"saree\" 👗", description = "d",
        imageUrl = "https://shop.example/1.jpg", faviconUrl = "https://shop.example/f.ico", domain = "shop.example",
        category = LinkCategory.PRODUCT, folderPath = "Shopping/Products/Sarees", tags = listOf(LinkTag("Shopping/Gifts", TagSource.USER, 5)),
        socialApp = "X", creatorId = "youtube:sam", isImage = true, price = "₹1,299", originalPrice = "₹1,999", priceApprox = true, soldOut = true,
        inCart = true, isOrder = true, orderedAt = 6, categoryLocked = true, titleLocked = true, userSorted = true, aiSortedAt = 7,
        createdAt = 1_000, updatedAt = 1_000, kind = LinkKind.MAP, detail = "Pune", favourite = true, seenAt = 8, durationSec = 90, brand = "Fab",
        creatorName = "Sam",
    )

    private suspend fun Env.removed(): List<RemovedLink> = links.observeRemoved().first()

    private suspend fun Env.kept(id: String, title: String = "File $id") =
        links.save(link("kept:$id", title, folder = "Files").copy(canonicalKey = "kept:sha-$id", kind = LinkKind.FILE)).id

    @Test
    fun removeAndBringBackRestoresEverything() = envTest { e ->
        val id = e.links.save(full).id
        // A new field of LinkItem must be added to `full` (and then to RemovedSql), or it would be lost here.
        val plain = LinkItem(url = "", canonicalKey = "", title = "", domain = "", category = LinkCategory.WEBSITE, folderPath = "", createdAt = 0, updatedAt = 0)
        LinkItem::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) && it.name != "id" }.forEach {
            it.isAccessible = true
            assertFalse("${it.name} is not covered", it.get(plain) == it.get(full))
        }
        val collection = (e.profiles.create("Gifts", "", null) as Outcome.Ok).value
        e.profiles.addLinks(collection, listOf(id))
        val before = e.links.get(id)!!

        e.links.delete(listOf(id))
        assertNull(e.links.get(id))
        assertEquals(emptyList<LinkItem>(), e.links.observeAll().first())
        assertEquals(listOf(before), e.removed().map { it.link })
        assertFalse("Shopping/Gifts" in e.folderPaths() && e.folderOrigin("Shopping/Gifts") == "AUTO")

        assertEquals(1, e.links.restore(listOf(id)))
        assertEquals(before, e.links.get(id))
        assertEquals(listOf(id), e.profiles.linkIds(collection))
        assertTrue("Shopping/Products/Sarees" in e.folderPaths())
        assertEquals(0L, e.count("removed_links"))
        assertEquals(0, e.links.restore(listOf(id)))
    }

    @Test
    fun linksDeletedWithTheirFolderCanComeBackToo() = envTest { e ->
        val id = e.links.save(link("https://a.example/1", folder = "Websites/Travel/Goa")).id
        e.folders.delete("Websites/Travel", FolderDeleteMode.DELETE_LINKS)
        assertEquals(listOf(id), e.removed().map { it.link.id })
        e.links.restore(listOf(id))
        assertEquals("Websites/Travel/Goa", e.links.get(id)!!.folderPath)
        assertTrue("Websites/Travel" in e.folderPaths())
    }

    @Test
    fun savedAgainMeanwhile_theNewRowStaysAndGetsWhatOnlyTheOldOneHad() = envTest { e ->
        val old = e.links.save(link("https://a.example/1", "Old title", "Shopping/Products", LinkCategory.PRODUCT).copy(price = "₹5", favourite = true, tags = listOf(LinkTag("Shopping/Gifts", TagSource.USER, 1)))).id
        e.links.setInCart(listOf(old), true)
        val collection = (e.profiles.create("Gifts", "", null) as Outcome.Ok).value
        e.profiles.addLinks(collection, listOf(old))
        e.links.delete(listOf(old))
        val new = e.links.save(link("https://a.example/1", "New title", "Shopping/Products", LinkCategory.PRODUCT, created = 2_000).copy(price = "₹7")).id

        assertEquals(1, e.links.restore(listOf(old)))
        val row = e.links.get(new)!!
        assertEquals(1L, e.count("links"))
        assertEquals("New title", row.title)
        assertEquals("₹7", row.price)
        assertTrue(row.inCart && row.favourite)
        assertEquals(listOf("Shopping/Gifts"), row.tags.map { it.folderPath })
        assertEquals(listOf(new), e.profiles.linkIds(collection))
    }

    @Test
    fun emptyingDeletesKeptFilesOfRemovedItemsOnly() = envTest { e ->
        val ids = listOf("a", "b", "c").map { e.kept(it) }
        e.links.delete(ids.take(2))
        assertEquals(emptyList<String>(), e.files.deleted)
        e.links.purgeRemoved(listOf(ids[0]))
        assertEquals(listOf("a"), e.files.deleted)
        assertEquals(listOf(ids[1]), e.removed().map { it.link.id })
        e.links.purgeRemoved()
        assertEquals(listOf("a", "b"), e.files.deleted)
        assertEquals(0L, e.count("removed_links"))
        assertNotNull(e.links.get(ids[2]))
    }

    @Test
    fun aFailedRemoveChangesNothing() = envTest { e ->
        val ids = listOf(e.links.save(link("https://a.example/1")).id, e.links.save(link("https://a.example/2")).id)
        e.db.write { it.execSQL("CREATE TRIGGER t BEFORE INSERT ON removed_links WHEN NEW.id = ${ids[0]} BEGIN SELECT RAISE(ABORT, 'no'); END") }
        assertTrue(runCatching { e.links.delete(ids) }.isFailure)
        assertEquals(2L, e.count("links"))
        assertEquals(0L, e.count("removed_links"))
    }

    @Test
    fun keptFiles_copiedCountedAndNeverOutsideTheirFolder() = runTest {
        val app = RuntimeEnvironment.getApplication()
        val keeper = AppFileKeeper(app)
        val folder = File(app.filesDir, "saved_files")
        fun serve(uri: String, bytes: Long) = shadowOf(app.contentResolver).registerInputStream(Uri.parse(uri), object : InputStream() {
            var left = bytes
            override fun read(): Int = if (left-- > 0) 1 else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int =
                if (left <= 0) -1 else minOf(left, len.toLong()).toInt().also { left -= it }
        })
        val limit = 25L * 1024 * 1024

        serve("content://other.app/ok", limit)
        val kept = (keeper.keep("content://other.app/ok") as Outcome.Ok).value
        assertEquals(limit, kept.size)
        assertEquals(limit, File(folder, kept.id).listFiles()!!.single().length())

        serve("content://other.app/big", limit + 1)
        assertEquals(Outcome.Failed(Failure.TOO_LARGE), keeper.keep("content://other.app/big"))
        val secret = File(app.filesDir, "secret").apply { writeText("s") }
        for (own in listOf("file://${secret.path}", secret.path, "content://${app.packageName}.kept/saved/x", "content://0@${app.packageName}.kept/saved/x")) {
            assertEquals(own, Outcome.Failed(Failure.UNSUPPORTED), keeper.keep(own))
        }
        assertEquals("nothing half-copied stays", listOf(kept.id), folder.list()!!.toList())

        // FileProvider compares paths with "/", so on Windows it cannot give an address; CI (Linux) checks this part.
        if (File.separatorChar == '/') {
            val found = keeper.find(kept.id)!!
            assertEquals(kept.name, found.name)
            assertEquals("content://${app.packageName}.kept/saved/${kept.id}/${kept.name}", found.uri)
        }
        for (bad in listOf("../secret", "", ".", "..", kept.id + "/../../secret")) {
            keeper.delete(bad)
            assertNull(keeper.find(bad))
        }
        assertTrue(secret.exists() && File(folder, kept.id).exists())
        keeper.delete(kept.id)
        assertNull(keeper.find(kept.id))
    }
}
