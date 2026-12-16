package com.stashista.core.data

import com.stashista.core.model.TagSource
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderDeleteImpact
import kotlin.system.measureTimeMillis

@RunWith(RobolectricTestRunner::class)
class FolderStatsTest {
    private fun lookup(tree: com.stashista.core.model.FolderTree) = tree.nodes.associateBy { it.path }

    @Test
    fun aLinkCountsOncePerFolderEvenWhenTaggedInSubfolders_d07() = envTest { e ->
        val a = e.links.save(link("https://a.test/1", folder = "Projects")).id
        e.links.addTag(listOf(a), "Projects/Alpha", TagSource.USER)
        e.links.addTag(listOf(a), "Projects/Beta", TagSource.USER)
        val b = e.links.save(link("https://a.test/2", folder = "Projects/Alpha")).id
        e.links.addTag(listOf(b), "Projects/Alpha/Deep", TagSource.USER)
        val nodes = lookup(LibraryFolderSource.tree(e.db.readableDatabase))
        assertEquals(1 to 2, nodes.getValue("Projects").let { it.directLinks to it.totalLinks })
        assertEquals(2 to 2, nodes.getValue("Projects/Alpha").let { it.directLinks to it.totalLinks })
        assertEquals(1 to 1, nodes.getValue("Projects/Alpha/Deep").let { it.directLinks to it.totalLinks })
        assertEquals(1, nodes.getValue("Projects/Beta").totalLinks)
        assertEquals(2, LibraryFolderSource.tree(e.db.readableDatabase).linkCount)
    }

    @Test
    fun emptyFoldersStayInTheTreeWithZeroCounts_d07() = envTest { e ->
        e.folders.create(null, "Empty")
        val n = lookup(LibraryFolderSource(e.db, e.links).observeTree().first()).getValue("Empty")
        assertEquals(0, n.directLinks + n.totalLinks)
    }

    @Test
    fun usersFoldersCarryPlatformAndCreatorCount_d07() = envTest { e ->
        e.folders.ensure("Social/Instagram/Users")
        e.folders.ensure("Social/YouTube/Channels")
        e.folders.ensure("Social/Instagram/Reels")
        e.db.write("creators") { d ->
            d.execSQL("INSERT INTO creators(id, platform, handle, profile_url) VALUES ('i:a','Instagram','a','u'),('i:b','instagram','b','u'),('y:c','YouTube','c','u')")
        }
        val n = lookup(LibraryFolderSource.tree(e.db.readableDatabase))
        assertEquals("Instagram" to 2, n.getValue("Social/Instagram/Users").let { it.creatorPlatform to it.creatorCount })
        assertEquals("YouTube" to 1, n.getValue("Social/YouTube/Channels").let { it.creatorPlatform to it.creatorCount })
        assertNull(n.getValue("Social/Instagram/Reels").creatorPlatform)
    }

    @Test
    fun fiveThousandLinksAndFiveHundredFoldersStayFast() = envTest { e ->
        e.db.write("folders", "links", "link_tags") { d ->
            for (f in 0 until 500) d.execSQL("INSERT INTO folders(path, parent_path, origin, created_at) VALUES ('F$f', NULL, 'USER', 1)")
            for (i in 0 until 5000) {
                d.execSQL(
                    "INSERT INTO links(url, canonical_key, title, domain, category, folder_path, created_at, updated_at) " +
                        "VALUES ('https://x.test/$i', 'k$i', 't', 'x.test', 'WEBSITE', 'F${i % 500}', 1, 1)",
                )
                d.execSQL("INSERT INTO link_tags(link_id, folder_path, source, created_at) SELECT id, 'F${(i + 1) % 500}', 'USER', 1 FROM links WHERE canonical_key = 'k$i'")
            }
        }
        var tree = LibraryFolderSource.tree(e.db.readableDatabase)
        val ms = measureTimeMillis { tree = LibraryFolderSource.tree(e.db.readableDatabase) }
        assertEquals(5000, tree.linkCount)
        assertEquals(20, tree.nodes.first { it.path == "F7" }.totalLinks)
        assertTrue("took $ms ms", ms < 500)
    }

    @Test
    fun deleteImpactCountsEachLinkOnceAndTagOnlyLinksSeparately_fix21() = envTest { e ->
        val a = e.links.save(link("https://a.test/1", folder = "P/A")).id
        e.links.addTag(listOf(a), "P/B", TagSource.USER)
        e.links.addTag(listOf(a), "P/C", TagSource.USER)
        val t = e.links.save(link("https://a.test/2", folder = "Other")).id
        e.links.addTag(listOf(t), "P/A", TagSource.USER)
        e.links.addTag(listOf(t), "P/B", TagSource.USER)
        assertEquals(FolderDeleteImpact(subfolders = 3, mainLinks = 1, taggedOnlyLinks = 1), e.folders.deleteImpact("P"))
    }

    @Test
    fun openGivesEachKindOfSource() = envTest { e ->
        val preview = LibraryFolderSource(e.db, e.links)
        val sources = DataFolderSources(LibraryFolderSource(e.db, e.links), e.db, e.links) { preview }
        assertEquals(FolderSourceRef.Library, sources.open(FolderSourceRef.Library).ref)
        assertEquals(FolderSourceRef.MyProfile(1), sources.open(FolderSourceRef.MyProfile(1)).ref)
        assertEquals(FolderSourceRef.SavedProfile(2), sources.open(FolderSourceRef.SavedProfile(2)).ref)
        assertSame(preview, sources.open(FolderSourceRef.ImportPreview("t")))
    }
}
