package com.stashista.core.data

import com.stashista.core.model.BackupContentException
import com.stashista.core.model.BackupError
import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.DataCounts
import com.stashista.core.model.LinkKind
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private fun web(url: String, title: String = "T", folder: String = "Websites/example.com", updated: Long = 1_000) =
    link(url, title, folder).copy(canonicalKey = CanonicalKeys.keyOf(url), updatedAt = updated)

private fun kept(id: String, sha: Char = 'a') = link("kept:$id", "Bill.pdf", "Files").copy(
    canonicalKey = "kept:" + sha.toString().repeat(64), domain = "", kind = LinkKind.FILE, detail = "PDF, 2 MB",
)

/** Read from the database: the shared list behind `observeAll` may still hold the value of a moment ago. */
private suspend fun Env.all() = db.read { LinkSql.query(it) }

private const val HEADER = """{"t":"backup","format":"linknest","schema":1}"""
private const val END = """{"t":"end"}"""
private fun file(vararg lines: String) = (lines.joinToString("\n") + "\n").toByteArray()

@RunWith(RobolectricTestRunner::class)
class BackupMergeTest {

    @Test
    fun mergeAddsAndKeepsTheNewerRowWithoutLosingAnything() = envTest { old ->
        val changed = old.links.save(web("https://example.com/changed", "Backup title", "Recipes", updated = 1)).id
        old.links.setInCart(listOf(changed), true)
        old.links.save(web("https://example.com/only-backup"))
        val bytes = old.backup()

        val env = Env(backgroundScope)
        env.db.write { d ->
            val mine = web("https://example.com/changed", "Phone title", "Ideas", updated = Long.MAX_VALUE)
            FolderSql.ensureTree(d, "Ideas", 1)
            d.insertOrThrow("links", null, LinkSql.values(mine, "Ideas"))
        }
        env.links.save(web("https://example.com/only-phone"))
        val before = env.dump()
        val expected = env.content().count(bytes.stream())
        assertEquals("count changes nothing", before, env.dump())

        assertEquals(expected, env.content().read(bytes.stream()))
        assertEquals(2, expected.links)
        val all = env.all().associateBy { it.url }
        assertEquals(3, all.size)
        val merged = all.getValue("https://example.com/changed")
        assertEquals("Phone title", merged.title)
        assertEquals("Ideas", merged.folderPath)
        assertTrue("the backup's folder is a tag now", merged.tags.any { it.folderPath == "Recipes" })
        assertEquals(DataCounts(), env.content().read(bytes.stream()))
    }

    @Test
    fun replaceRemovesTheOldDataAndNeverTakesAFileAddressFromTheBackup() = envTest { env ->
        env.links.save(kept("1".repeat(32)))
        val bytes = env.backup()

        // Same phone, same file still here under another ID: the phone's own address stays.
        env.links.delete(env.all().map { it.id })
        env.links.purgeRemoved()
        env.files.deleted.clear()
        env.links.save(kept("2".repeat(32)))
        env.links.save(kept("3".repeat(32), sha = 'b'))
        env.links.save(web("https://example.com/later"))
        env.content().replace(bytes.stream())
        assertEquals(listOf("kept:" + "2".repeat(32)), env.all().map { it.url })
        assertEquals(listOf("3".repeat(32)), env.files.deleted)

        // Nothing here any more: the address is new and points at no file.
        env.links.delete(env.all().map { it.id })
        env.links.purgeRemoved()
        env.content().replace(bytes.stream())
        val url = env.all().single().url
        assertTrue(url, url.matches(Regex("kept:[0-9a-f]{32}")))
        assertNotEquals("kept:" + "1".repeat(32), url)
    }

    @Test
    fun aFailureInTheMiddleChangesNothingAndWritesGoOnAfterIt() = envTest { env ->
        env.fill()
        val bytes = env.backup()
        env.links.save(web("https://example.com/later"))
        val before = env.dump()
        val photos = env.photosDir.list()!!.sorted()

        // Cut off, and a stream that fails (as a bad last piece would) after everything was read.
        val cut = bytes.copyOf(bytes.size - 20)
        val failing = object : InputStream() {
            val whole = ByteArrayInputStream(bytes)
            override fun read(): Int = whole.read().also { if (it < 0) throw IOException("bad tag") }
            override fun read(b: ByteArray, off: Int, len: Int): Int = whole.read(b, off, len).also { if (it < 0) throw IOException("bad tag") }
        }
        for (input in listOf(ByteArrayInputStream(cut), failing)) {
            assertFailsWith<IOException> { env.content().replace(input) }
            assertEquals(before, env.dump())
            assertEquals(photos, env.photosDir.list()!!.sorted())
        }
        env.pending.add("https://example.com/after", null, null)
        assertEquals(2, env.pending.observeCount().first())
    }

    @Test
    fun writesWaitWhileARestoreRuns() = envTest { env ->
        env.links.save(web("https://example.com/a"))
        val bytes = env.backup()
        val reached = CountDownLatch(1)
        val release = CountDownLatch(1)
        val slow = object : InputStream() {
            val whole = ByteArrayInputStream(bytes)
            override fun read(): Int = whole.read()
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                reached.countDown()
                release.await(10, TimeUnit.SECONDS)
                return whole.read(b, off, len)
            }
        }
        withContext(Dispatchers.Default) {
            val restore = async(Dispatchers.IO) { env.content().replace(slow) }
            assertTrue(reached.await(10, TimeUnit.SECONDS))
            val save = async { env.pending.add("https://example.com/during", null, null) }
            delay(200)
            assertFalse(save.isCompleted)
            release.countDown()
            restore.await()
            save.await()
        }
        assertEquals("the waiting row was added after the replace", 1, env.pending.observeCount().first())
    }

    @Test
    fun aFileThatIsNotOursIsRefused() = envTest { env ->
        env.links.save(web("https://example.com/mine"))
        val before = env.dump()
        suspend fun error(bytes: ByteArray) = assertFailsWith<BackupContentException> { env.content().replace(bytes.stream()) }.error

        assertEquals(BackupError.NOT_A_BACKUP, error(file("""{"format":"other"}""")))
        assertEquals(BackupError.NEWER_VERSION, error(file("""{"t":"backup","format":"linknest","schema":2}""", END)))
        assertEquals(BackupError.DAMAGED, error(file(HEADER)))
        assertEquals(BackupError.DAMAGED, error(file(HEADER, END, END)))
        assertEquals(BackupError.DAMAGED, error(file(HEADER, "[".repeat(100_000), END)))
        assertEquals(BackupError.DAMAGED, error(file(HEADER, """{"t":"history","url":"https://example.com","title":"x","visited_at":"now"}""", END)))
        assertEquals(BackupError.DAMAGED, error(file(HEADER, """{"t":"folders","path":"A"}""", END)))
        assertEquals(BackupError.TOO_LARGE, error(file(HEADER, "x".repeat(5 * 1024 * 1024), END)))
        val history = """{"t":"history","url":"https://example.com","title":"x","visited_at":1}"""
        assertEquals(BackupError.TOO_LARGE, error(file(HEADER, *Array(10_001) { history }, END)))
        assertEquals(before, env.dump())
    }

    @Test
    fun hostileRowsAreLeftOutAndUnknownThingsIgnored() = envTest { env ->
        env.links.save(web("https://example.com/a"))
        val good = String(env.backup()).lines().single { it.startsWith("{") && "\"t\":\"link\"" in it }
        val bad = good.replace("example.com\\/a", "example.com\\/b")
        val script = bad.replace("https:\\/\\/example.com\\/b\"", "javascript:alert(1)\"")
        val inside = kept("../../databases/stashista.db")
        val escape = org.json.JSONObject(RemovedSql.encode(inside.copy(canonicalKey = "kept:short"))).put("t", "link").toString()
        val bytes = file(
            HEADER,
            """{"t":"from_the_future","anything":[1,2]}""",
            good.replace("{\"", "{\"new_field\":7,\""),
            script,
            escape,
            """{"t":"history","url":"file:///data/data/x","title":"x","visited_at":1}""",
            """{"t":"pending","url":"intent://x#Intent;end","added_at":1,"attempts":0}""",
            """{"t":"settings","name":"not_a_setting","value":"1"}""",
            """{"t":"settings","name":"photo_file","value":"..\/..\/x"}""",
            END,
        )
        val target = Env(backgroundScope)
        assertEquals(1, target.content().read(bytes.stream()).links)
        val saved = target.all().single()
        assertEquals("https://example.com/a", saved.url)
        assertNull(target.links.findByUrl("javascript:alert(1)"))
        for (table in listOf("history", "pending", "settings")) assertEquals(table, 0L, target.count(table))
        assertEquals(emptyList<File>(), target.photosDir.listFiles()!!.toList())
    }

    @Test
    fun aFourthCollectionBecomesASavedProfileAndARemovedLinkComesBack() = envTest { old ->
        val id = old.links.save(web("https://example.com/in-collection")).id
        val fourth = (old.profiles.create("Fourth", "", null) as com.stashista.core.model.Outcome.Ok).value
        old.profiles.addLinks(fourth, listOf(id))
        val gone = old.links.save(web("https://example.com/removed")).id
        old.profiles.addLinks(fourth, listOf(gone))
        old.links.delete(listOf(gone))
        val bytes = old.backup()

        val env = Env(backgroundScope)
        repeat(3) { env.profiles.create("Mine $it", "", null) }
        val counts = env.content().read(bytes.stream())
        assertEquals(0, counts.profiles)
        assertEquals(1, counts.savedProfiles)
        assertEquals(1L, env.count("saved_links"))
        val removed = env.links.observeRemoved().first().single().link
        assertEquals(1, env.links.restore(listOf(removed.id)))
        assertEquals(2, env.all().size)
        val next = env.links.save(web("https://example.com/next")).id
        assertTrue(next > removed.id)
    }
}
