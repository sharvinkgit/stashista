package com.stashista.core.ui

import com.stashista.core.model.FolderNode
import com.stashista.core.model.FolderOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderVisibilityTest {
    private fun node(path: String, total: Int = 0, origin: FolderOrigin = FolderOrigin.AUTO, platform: String? = null, creators: Int = 0) =
        FolderNode(path, origin, total, total, platform, creators)

    private val nodes = listOf(
        node("Social", origin = FolderOrigin.DEFAULT),
        node("Social/Instagram", 3, FolderOrigin.DEFAULT),
        node("Social/Instagram/Users", 0, FolderOrigin.DEFAULT, "instagram", creators = 0),
        node("Social/YouTube", 0, FolderOrigin.DEFAULT),
        node("Social/YouTube/Channels", 0, FolderOrigin.DEFAULT, "youtube", creators = 2),
        node("Shopping", origin = FolderOrigin.DEFAULT),
        node("Websites", origin = FolderOrigin.DEFAULT),
        node("Cooking", 0, FolderOrigin.USER),
        node("Cooking/Old", 0),
        node("Travel", 0),
        node("Travel/Goa/Beaches", 2),
        node("Travel/Goa", 2),
    )

    private fun shown(showEmpty: Boolean = false) = visibleFolders(nodes, showEmpty).map { it.path }

    @Test fun emptyFoldersAreHiddenExceptTheRootsAndUserFolders_d19() {
        val s = shown()
        assertTrue("Social" in s && "Shopping" in s && "Websites" in s)
        assertTrue("Cooking" in s)
        assertTrue("Cooking/Old" !in s)
        assertTrue("Travel" in s) // empty itself, but the parent of Travel/Goa
        assertTrue("Social/YouTube" in s) // parent of a Channels folder with creators
    }

    @Test fun usersAndChannelsNeedCreators_d19() {
        val s = shown()
        assertTrue("Social/Instagram/Users" !in s)
        assertTrue("Social/YouTube/Channels" in s)
    }

    @Test fun parentsOfVisibleFoldersStayEvenWhenEmpty_d19() {
        assertTrue("Travel/Goa" in shown() && "Travel/Goa/Beaches" in shown())
    }

    @Test fun showEmptyFoldersShowsEverything_d19() {
        assertEquals(nodes.map { it.path }, shown(showEmpty = true))
    }

    @Test fun mainRootsComeFirstThenAToZ_d18() {
        val rows = folderRows(visibleFolders(nodes, false), emptySet()).map { it.name }
        assertEquals(listOf("Social", "Shopping", "Websites", "Cooking", "Travel"), rows)
    }

    @Test fun expandedFoldersShowTheirChildrenIndented_d18() {
        val rows = folderRows(visibleFolders(nodes, false), setOf("social"))
        assertEquals(listOf("Social", "Instagram", "YouTube", "Shopping"), rows.take(4).map { it.name })
        assertEquals(listOf(0, 1, 1, 0), rows.take(4).map { it.depth })
    }

    @Test fun aCollapsedTopFolderPreviewsItsFourFullestSubfolders_d20() {
        val many = listOf(node("Social", 20, FolderOrigin.DEFAULT)) +
            listOf("A" to 1, "B" to 5, "C" to 3, "D" to 9, "E" to 7, "F" to 0).map { node("Social/${it.first}", it.second) }
        val row = folderRows(visibleFolders(many, true), emptySet()).first()
        assertEquals(listOf("D" to 9, "E" to 7, "B" to 5, "C" to 3), row.preview)
        assertEquals(emptyList<Pair<String, Int>>(), folderRows(visibleFolders(many, true), setOf("Social")).first().preview)
    }

    @Test fun searchMatchesNameOrPathAndPutsNamesThatStartWithTheTextFirst_d21() {
        val all = listOf(node("Cooking", 1), node("Cooking/South Indian", 1), node("Travel/Goa", 1), node("Social/Instagram/Reels", 1), node("Reels", 1))
        assertEquals(listOf("Reels", "Social/Instagram/Reels"), searchFolders(all, "reel").map { it.path })
        assertEquals(listOf("Cooking/South Indian"), searchFolders(all, "cooking/so").map { it.path })
        assertEquals(emptyList<FolderNode>(), searchFolders(all, "  "))
    }

    @Test fun openFoldersFollowARenameOrDelete_d23() {
        val open = setOf("Cooking", "Cooking/South", "Travel")
        assertEquals(setOf("Food", "Food/South", "Travel"), open.followRename("Cooking", "Food"))
        assertEquals(setOf("Travel"), open.followRename("Cooking", null))
        assertEquals(setOf("Cooking", "Travel"), open.onlyExisting(listOf(node("cooking"), node("Travel"))))
    }

    @Test fun subfolderOptionsCountDistinctLinksFullestFirst_d26() {
        val links = listOf(
            sampleLink(1, folderPath = "Cooking/South"),
            sampleLink(2, folderPath = "Cooking/South/Idli"),
            sampleLink(3, folderPath = "Cooking/Desserts").copy(tags = listOf(com.stashista.core.model.LinkTag("Cooking/South", com.stashista.core.model.TagSource.USER, 0))),
            sampleLink(4, folderPath = "Cooking"),
        )
        val options = subfolderOptions("Cooking", links)
        assertEquals(listOf("South" to 3, "Desserts" to 1), options.map { it.name to it.count })
        assertEquals(listOf(1L, 2L, 3L), filterBySubfolder(links, "cooking/south").map { it.id })
    }
}
