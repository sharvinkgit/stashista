package com.stashista.core.data

import app.cash.turbine.test
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderDeleteImpact
import com.stashista.core.model.FolderDeleteMode
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.Outcome
import com.stashista.core.model.TagSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FolderRepositoryTest {

    private suspend fun Env.save(url: String, folder: String, category: LinkCategory = LinkCategory.WEBSITE) =
        links.save(link(url, folder = folder, category = category)).id

    @Test
    fun seedDefaultsCreatesTheWholeDefaultTreeOnce_d01() = envTest { e ->
        e.folders.seedDefaults()
        e.folders.seedDefaults()
        assertEquals(FolderNormalizer.DEFAULT_FOLDERS.sorted(), e.folderPaths().sorted())
        assertEquals("DEFAULT", e.folderOrigin("Social/Instagram/Reels"))
    }

    @Test
    fun ensureKeepsTheStoredSpellingAndOriginsOnlyGetStronger_d06_d08() = envTest { e ->
        e.db.write("folders") { it.execSQL("INSERT INTO folders(path,parent_path,origin,created_at) VALUES('Reading/iOS Tips','Reading','AUTO',1)") }
        e.db.write("folders") { it.execSQL("INSERT INTO folders(path,parent_path,origin,created_at) VALUES('Reading',NULL,'AUTO',1)") }

        assertEquals("Reading/iOS Tips", e.folders.ensure("reading/IOS tips", FolderOrigin.AUTO))
        assertEquals("AUTO", e.folderOrigin("Reading/iOS Tips"))
        e.folders.ensure("Reading/iOS Tips", FolderOrigin.USER)
        assertEquals("USER", e.folderOrigin("Reading/iOS Tips"))
        e.folders.ensure("Reading/iOS Tips", FolderOrigin.AUTO)
        assertEquals("USER", e.folderOrigin("Reading/iOS Tips"))
        assertEquals("Websites", e.folders.ensure("   "))
        assertEquals("DEFAULT", e.folderOrigin("Websites"))
    }

    @Test
    fun createReportsEveryProblem_d10() = envTest { e ->
        assertEquals(Outcome.Failed(Failure.EMPTY_NAME), e.folders.create(null, "  "))
        assertEquals(Outcome.Failed(Failure.NAME_TOO_LONG), e.folders.create(null, "x".repeat(41)))
        assertEquals(Outcome.Failed(Failure.INVALID_NAME), e.folders.create(null, "a/b"))
        assertEquals(Outcome.Failed(Failure.INVALID_NAME), e.folders.create(null, "..."))
        assertEquals(Outcome.Failed(Failure.INVALID_PARENT), e.folders.create("***", "Name"))
        assertEquals(Outcome.Failed(Failure.TOO_DEEP), e.folders.create("A/B/C/D/E", "F"))

        assertEquals(Outcome.Ok("Reading"), e.folders.create(null, "reading"))
        assertEquals("USER", e.folderOrigin("Reading"))
        assertEquals(Outcome.Ok("Reading/Books"), e.folders.create("Reading", "books"))
        assertEquals(Outcome.Failed(Failure.ALREADY_EXISTS), e.folders.create("READING", "Books"))
    }

    @Test
    fun renameTakesLinksTagsAndSubfoldersAlongAndMakesTheFolderUser_d08_d11() = envTest { e ->
        val inside = e.save("https://a.example/1", "Projects/Alpha")
        val deeper = e.save("https://a.example/2", "Projects/Alpha/Sub")
        val tagged = e.save("https://a.example/3", "Reading")
        e.links.addTag(listOf(tagged), "Projects/Alpha/Sub", TagSource.AI)
        assertEquals("AUTO", e.folderOrigin("Projects/Alpha"))

        assertEquals(Outcome.Ok("Projects/Beta"), e.folders.rename("projects/alpha", "beta"))

        assertEquals("Projects/Beta", e.links.get(inside)!!.folderPath)
        assertEquals("Projects/Beta/Sub", e.links.get(deeper)!!.folderPath)
        assertEquals(listOf("Projects/Beta/Sub"), e.links.get(tagged)!!.tags.map { it.folderPath })
        assertTrue("Projects/Alpha" !in e.folderPaths() && "Projects/Alpha/Sub" !in e.folderPaths())
        assertEquals("USER", e.folderOrigin("Projects/Beta"))
        assertEquals(Outcome.Failed(Failure.NOT_FOUND), e.folders.rename("Nowhere", "x"))
        assertEquals(Outcome.Failed(Failure.EMPTY_NAME), e.folders.rename("Projects/Beta", " "))
    }

    @Test
    fun renameToAnExistingNameMergesTheFolders_d11() = envTest { e ->
        val a = e.save("https://a.example/1", "Projects/Alpha/Sub")
        val b = e.save("https://a.example/2", "Projects/Beta/Sub")
        val c = e.save("https://a.example/3", "Projects/Beta")

        assertEquals(Outcome.Ok("Projects/Beta"), e.folders.rename("Projects/Alpha", "Beta"))

        assertEquals(setOf("Projects/Beta/Sub"), setOf(a, b).map { e.links.get(it)!!.folderPath }.toSet())
        assertEquals("Projects/Beta", e.links.get(c)!!.folderPath)
        assertEquals(listOf("Projects", "Projects/Beta", "Projects/Beta/Sub"), e.folderPaths().filter { it.startsWith("Projects") })
    }

    @Test
    fun moveToAnotherParentAndToTheTopCarriesEverythingAlong_d12() = envTest { e ->
        val link = e.save("https://a.example/1", "Projects/Alpha/Sub")
        e.folders.create(null, "Reading")

        assertEquals(Outcome.Ok("Reading/Alpha"), e.folders.move("Projects/Alpha", "Reading"))
        assertEquals("Reading/Alpha/Sub", e.links.get(link)!!.folderPath)
        assertFalse("Projects/Alpha" in e.folderPaths())

        assertEquals(Outcome.Ok("Alpha"), e.folders.move("Reading/Alpha", null))
        assertEquals("Alpha/Sub", e.links.get(link)!!.folderPath)
    }

    @Test
    fun moveRefusesWhatCannotWork_d12() = envTest { e ->
        e.save("https://a.example/1", "Projects/Alpha/Sub")
        e.folders.create(null, "A")
        e.folders.create("A", "B")
        e.folders.create("A/B", "C")
        e.folders.create("A/B/C", "D")

        assertEquals(Outcome.Failed(Failure.INSIDE_ITSELF), e.folders.move("Projects", "Projects/Alpha"))
        assertEquals(Outcome.Failed(Failure.INSIDE_ITSELF), e.folders.move("Projects", "Projects"))
        assertEquals(Outcome.Failed(Failure.NOT_FOUND), e.folders.move("Nowhere", null))
        assertEquals(Outcome.Failed(Failure.INVALID_PARENT), e.folders.move("Projects", "Nowhere"))
        // Projects/Alpha/Sub is three levels; below A/B/C/D (four levels) it would be seven.
        assertEquals(Outcome.Failed(Failure.TOO_DEEP), e.folders.move("Projects", "A/B/C/D"))
        assertTrue("Projects/Alpha/Sub" in e.folderPaths())
    }

    @Test
    fun deleteKeepingLinksMovesThemAndTheirTagsToTheParent_d13() = envTest { e ->
        val inside = e.save("https://a.example/1", "Projects/Alpha")
        val deeper = e.save("https://a.example/2", "Projects/Alpha/Sub")
        val tagged = e.save("https://a.example/3", "Reading")
        e.links.addTag(listOf(tagged), "Projects/Alpha/Sub", TagSource.AI)
        val parentOnly = e.save("https://a.example/4", "Projects")

        assertEquals(Outcome.Ok(Unit), e.folders.delete("Projects/Alpha", FolderDeleteMode.MOVE_LINKS_TO_PARENT))

        assertEquals("Projects", e.links.get(inside)!!.folderPath)
        assertEquals("Projects", e.links.get(deeper)!!.folderPath)
        assertEquals(listOf("Projects"), e.links.get(tagged)!!.tags.map { it.folderPath })
        assertEquals("Projects", e.links.get(parentOnly)!!.folderPath)
        assertTrue(e.folderPaths().none { it.startsWith("Projects/") })
    }

    @Test
    fun deletingATopFolderKeepingLinksSendsThemToWebsitesOrBackToADefaultRoot_d13() = envTest { e ->
        val plain = e.save("https://a.example/1", "Reading")
        val shop = e.save("https://shop.example/1", "Shopping", LinkCategory.PRODUCT)

        e.folders.delete("Reading", FolderDeleteMode.MOVE_LINKS_TO_PARENT)
        e.folders.delete("Shopping", FolderDeleteMode.MOVE_LINKS_TO_PARENT)

        assertEquals("Websites", e.links.get(plain)!!.folderPath)
        assertEquals("Shopping", e.links.get(shop)!!.folderPath) // a default root is added back at once
        assertTrue("Websites" in e.folderPaths() && "Shopping" in e.folderPaths() && "Reading" !in e.folderPaths())
    }

    @Test
    fun deleteWithLinksRemovesOnlyMainLinksAnnouncesTheirKeysAndAddsDefaultsBack_d14_b09() = envTest { e ->
        val main = e.save("https://a.example/1", "Social/Instagram")
        val tagged = e.save("https://a.example/2", "Reading")
        e.links.addTag(listOf(tagged), "Social/Instagram", TagSource.USER)

        e.links.deletedKeys.test {
            assertEquals(Outcome.Ok(Unit), e.folders.delete("Social", FolderDeleteMode.DELETE_LINKS))
            assertEquals(setOf("key:https://a.example/1"), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }

        assertNull(e.links.get(main))
        assertTrue(e.links.get(tagged)!!.tags.isEmpty())
        assertTrue(FolderNormalizer.DEFAULT_FOLDERS.all { it in e.folderPaths() })
    }

    @Test
    fun deleteImpactCountsDistinctMainLinksAndTagOnlyLinks_d15() = envTest { e ->
        e.save("https://a.example/1", "Projects/Alpha")
        val both = e.save("https://a.example/2", "Projects/Alpha/Sub")
        e.links.addTag(listOf(both), "Projects/Alpha", TagSource.AI)
        val tagOnly = e.save("https://a.example/3", "Reading")
        e.links.addTag(listOf(tagOnly), "Projects/Alpha/Sub", TagSource.AI)
        e.links.addTag(listOf(tagOnly), "Projects/Alpha", TagSource.AI)

        assertEquals(FolderDeleteImpact(subfolders = 1, mainLinks = 2, taggedOnlyLinks = 1), e.folders.deleteImpact("Projects/Alpha"))
        assertEquals(FolderDeleteImpact(0, 0, 0), e.folders.deleteImpact("Nowhere"))
    }

    @Test
    fun emptyAutoFoldersGoBottomUpButUserAndDefaultFoldersStay_d09() = envTest { e ->
        e.folders.seedDefaults()
        e.folders.create(null, "Keep")
        e.folders.create("Keep", "Me")
        val auto = e.save("https://a.example/1", "Auto/Deep/Down")
        val user = e.save("https://a.example/2", "Keep/Me")
        val default = e.save("https://a.example/3", "Websites/example.com")

        e.links.delete(listOf(auto, user, default))

        val left = e.folderPaths()
        assertTrue(left.none { it.startsWith("Auto") })
        assertTrue("Keep/Me" in left)
        assertTrue(FolderNormalizer.DEFAULT_FOLDERS.all { it in left })
        assertFalse("Websites/example.com" in left)
    }

    @Test
    fun theStartupSweepRemovesEmptyAutoFoldersOnly_d09() = envTest { e ->
        e.folders.seedDefaults()
        e.folders.create(null, "Mine")
        val used = e.save("https://a.example/1", "Used/Here") // every link change already cleans up, so the strays come after it
        e.folders.ensure("Stray/Empty", FolderOrigin.AUTO)

        assertEquals(2, e.folders.cleanupEmptyAutoFolders())

        val left = e.folderPaths()
        assertTrue(left.none { it.startsWith("Stray") })
        assertTrue("Mine" in left && "Used/Here" in left)
        assertEquals(0, e.folders.cleanupEmptyAutoFolders())
        assertTrue(used > 0)
    }

    @Test
    fun aFolderStaysWhileAnyLinkOrTagIsInsideIt_d09() = envTest { e ->
        val a = e.save("https://a.example/1", "Auto/X")
        val b = e.save("https://a.example/2", "Elsewhere")
        e.links.addTag(listOf(b), "Auto/X", TagSource.AI)
        e.links.delete(listOf(a))
        assertTrue("Auto/X" in e.folderPaths())
        e.links.removeTag(listOf(b), "Auto/X")
        assertFalse("Auto" in e.folderPaths())
    }

    @Test
    fun observeAllIsOrderedByPathAndFollowsChanges() = envTest { e ->
        e.folders.observeAll().test {
            assertTrue(awaitItem().isEmpty())
            e.folders.create(null, "b")
            e.folders.create(null, "A")
            var last = awaitItem()
            while (last.size < 2) last = awaitItem()
            assertEquals(listOf("A", "B"), last.map { it.path })
            assertNotNull(last.first().createdAt)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
