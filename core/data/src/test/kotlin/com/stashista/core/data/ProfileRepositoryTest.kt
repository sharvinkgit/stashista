package com.stashista.core.data

import com.stashista.core.model.Failure
import com.stashista.core.model.Outcome
import com.stashista.core.model.fake.FakeStagedImport
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProfileRepositoryTest {
    private fun Outcome<Long>.id() = (this as Outcome.Ok).value

    @Test
    fun fourthProfileIsRefused() = envTest { e ->
        repeat(3) { e.profiles.create("P$it", "", null).id() }
        assertEquals(Outcome.Failed(Failure.PROFILE_LIMIT), e.profiles.create("P4", "", null))
        assertEquals(3L, e.count("my_profiles"))
    }

    @Test
    fun twoCreatesAtOnceCannotPassTheLimit() = envTest { e ->
        repeat(2) { e.profiles.create("P$it", "", null).id() }
        val results = listOf(async { e.profiles.create("A", "", null) }, async { e.profiles.create("B", "", null) }).awaitAll()
        assertEquals(1, results.count { it is Outcome.Ok })
        assertEquals(1, results.count { it == Outcome.Failed(Failure.PROFILE_LIMIT) })
        assertEquals(3L, e.count("my_profiles"))
    }

    @Test
    fun nameIsCleanedAndShareIdIsRandomHexAndKeptOnUpdate() = envTest { e ->
        assertEquals(Outcome.Failed(Failure.EMPTY_NAME), e.profiles.create("  \u202E  ", "x", null))
        val a = e.profiles.create("  Asha\u0000 Skin  ", "about", null).id()
        val b = e.profiles.create("B", "", null).id()
        val mine = e.profiles.mine(a)!!
        assertEquals("Asha Skin", mine.name)
        assertTrue(Regex("[0-9a-f]{32}").matches(mine.shareId))
        assertNotEquals(mine.shareId, e.profiles.mine(b)!!.shareId)
        assertEquals(Outcome.Ok(Unit), e.profiles.update(a, "Renamed", "new", null))
        assertEquals(mine.shareId, e.profiles.mine(a)!!.shareId)
        assertEquals("Renamed", e.profiles.mine(a)!!.name)
        assertEquals(Outcome.Failed(Failure.NOT_FOUND), e.profiles.update(999, "x", "", null))
        assertEquals(Outcome.Failed(Failure.EMPTY_NAME), e.profiles.update(a, " ", "", null))
    }

    @Test
    fun deletingAProfileKeepsItsLinks() = envTest { e ->
        val l = e.links.save(link("https://a.test/1")).id
        val p = e.profiles.create("P", "", null).id()
        e.profiles.addLinks(p, listOf(l))
        e.profiles.delete(p)
        assertEquals(1L, e.count("links"))
        assertEquals(0L, e.count("my_profile_links"))
        assertNull(e.profiles.mine(p))
    }

    @Test
    fun aDeletedLinkLeavesTheProfile() = envTest { e ->
        val a = e.links.save(link("https://a.test/1")).id
        val b = e.links.save(link("https://a.test/2")).id
        val p = e.profiles.create("P", "", null).id()
        e.profiles.addLinks(p, listOf(a, b))
        assertEquals(2, e.profiles.observeMine().first().single().linkCount)
        e.links.delete(listOf(a))
        assertEquals(listOf(b), e.profiles.linkIds(p))
        assertEquals(1, e.profiles.observeMine().first().single().linkCount)
    }

    @Test
    fun addLinksIgnoresNegativeUnknownAndRepeatedIds() = envTest { e ->
        val a = e.links.save(link("https://a.test/1")).id
        val p = e.profiles.create("P", "", null).id()
        e.profiles.addLinks(p, listOf(-1, 0, 9999, a, a))
        e.profiles.addLinks(p, listOf(a))
        e.profiles.addLinks(12345, listOf(a)) // no such profile: nothing happens
        assertEquals(listOf(a), e.profiles.linkIds(p))
        e.profiles.removeLinks(p, listOf(a))
        assertTrue(e.profiles.linkIds(p).isEmpty())
    }

    @Test
    fun linkIdsAreNewestFirst() = envTest { e ->
        val old = e.links.save(link("https://a.test/1", created = 100)).id
        val new = e.links.save(link("https://a.test/2", created = 200)).id
        val p = e.profiles.create("P", "", null).id()
        e.profiles.addLinks(p, listOf(old, new))
        assertEquals(listOf(new, old), e.profiles.linkIds(p))
    }

    @Test
    fun snapshotTitlesAreNumbered() = envTest { e ->
        suspend fun title(date: String) = (e.profiles.saveSnapshot(FakeStagedImport(sharedProfile(date = date))) as Outcome.Ok).value.title
        assertEquals("asha Skincare", title("2026-12-14"))
        assertEquals("asha Skincare 2026-12-15", title("2026-12-15"))
        assertEquals("asha Skincare 2026-12-15 (2)", title("2026-12-15"))
        assertEquals("asha Skincare 2026-12-15 (3)", title("2026-12-15"))
        val lib = (e.profiles.saveSnapshot(FakeStagedImport(sharedProfile(name = null, library = true))) as Outcome.Ok).value
        assertEquals("asha library", lib.title)
        assertTrue(lib.library && lib.name == null)
        assertEquals(5, e.profiles.observeSaved().first().size)
    }

    @Test
    fun snapshotSavesFoldersAndLinksAndDeleteRemovesThem() = envTest { e ->
        val staged = FakeStagedImport(sharedProfile(), listOf(sharedLink("https://a.test/1", "A/B"), sharedLink("https://a.test/2", "C")), folders = listOf("A/B", "C", "Empty"))
        val saved = (e.profiles.saveSnapshot(staged) as Outcome.Ok).value
        assertEquals(2, saved.linkCount)
        assertEquals(3L, e.count("saved_folders"))
        assertEquals(0L, e.count("links"))
        e.profiles.deleteSaved(saved.id)
        assertEquals(0L, e.count("saved_links") + e.count("saved_folders") + e.count("saved_profiles"))
    }

    @Test
    fun snapshotOf20000LinksIsFast() = envTest { e ->
        val links = List(20_000) { sharedLink("https://a.test/$it", "F/${it % 50}", "T/${it % 7}") }
        val start = System.nanoTime()
        val saved = (e.profiles.saveSnapshot(FakeStagedImport(sharedProfile(), links)) as Outcome.Ok).value
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(20_000, saved.linkCount)
        assertTrue("took $ms ms", ms < 5_000)
    }

    @Test
    fun aFailedSnapshotLeavesNothing() = envTest { e ->
        val broken = object : com.stashista.core.model.StagedImport by FakeStagedImport(sharedProfile(), listOf(sharedLink("https://a.test/1", "A"))) {
            override fun links() = kotlinx.coroutines.flow.flow<com.stashista.core.model.SharedLink> {
                emit(sharedLink("https://a.test/1", "A"))
                throw android.database.sqlite.SQLiteException("disk")
            }
        }
        assertEquals(Outcome.Failed(Failure.STORAGE), e.profiles.saveSnapshot(broken))
        assertEquals(0L, e.count("saved_profiles") + e.count("saved_links"))
    }

    @Test
    fun aStagingFileThatCannotBeReadFailsAndLeavesNothing() = envTest { e ->
        val broken = object : com.stashista.core.model.StagedImport by FakeStagedImport(sharedProfile()) {
            override fun links() = kotlinx.coroutines.flow.flow<com.stashista.core.model.SharedLink> {
                emit(sharedLink("https://a.test/1", "A"))
                throw java.io.IOException("staging file gone")
            }
        }
        assertEquals(Outcome.Failed(Failure.STORAGE), e.profiles.saveSnapshot(broken))
        assertEquals(0L, e.count("saved_profiles") + e.count("saved_links") + e.count("saved_folders"))
    }

    @Test
    fun photoFilesAreDeletedOnlyInsideThePhotoFolder() = envTest { e ->
        val inside = e.photosDir.resolve("a.jpg").apply { writeText("x") }
        val outsideDir = java.nio.file.Files.createTempDirectory("outside").toFile()
        val outside = outsideDir.resolve("b.jpg").apply { writeText("x") }
        val a = e.profiles.create("A", "", "a.jpg").id()
        val b = e.profiles.create("B", "", "../${outsideDir.name}/b.jpg").id()
        val c = e.profiles.create("C", "", outside.absolutePath).id()
        e.profiles.delete(b)
        e.profiles.delete(c)
        assertTrue(outside.exists())
        e.profiles.delete(a)
        assertFalse(inside.exists())
    }

    @Test
    fun aReplacedPhotoIsDeletedAndSavedPhotoIsSet() = envTest { e ->
        val old = e.photosDir.resolve("old.jpg").apply { writeText("x") }
        val keep = e.photosDir.resolve("new.jpg").apply { writeText("x") }
        val p = e.profiles.create("A", "", "old.jpg").id()
        e.profiles.update(p, "A", "", "new.jpg")
        assertFalse(old.exists())
        assertTrue(keep.exists())
        val s = (e.profiles.saveSnapshot(FakeStagedImport(sharedProfile())) as Outcome.Ok).value.id
        e.profiles.setSavedPhoto(s, "new.jpg")
        assertEquals("new.jpg", e.profiles.saved(s)!!.photoFile)
        e.profiles.deleteSaved(s)
        assertFalse(keep.exists())
    }
}
