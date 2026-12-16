package com.stashista.core.ui

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.FolderNode
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkSort
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.SourceInfo
import com.stashista.core.model.fake.FakeFolderSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

internal fun link(id: Long, title: String, folder: String, category: LinkCategory = LinkCategory.WEBSITE, created: Long = id, price: String? = null) =
    sampleLink(id, title, "https://example.com/$id", "example.com", category, folder, price = price).copy(createdAt = created)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1600dp-mdpi")
class FolderPageTest {
    @get:Rule val rule = createComposeRule()

    private val links = listOf(
        link(1, "Idli recipe", "Cooking/South Indian"),
        link(2, "Dosa batter", "Cooking/South Indian"),
        link(3, "Brownies", "Cooking/Desserts"),
        link(4, "Knife set", "Cooking", LinkCategory.PRODUCT, price = "₹1,299"),
        link(5, "Pressure cooker", "Cooking/South Indian", LinkCategory.PRODUCT, price = "₹2,499"),
    )
    private val all = SourceAbility.entries.toSet() - SourceAbility.REMOVE_FROM_PROFILE - SourceAbility.COPY_OUT
    private val taken = mutableListOf<Pair<LinkAction, Long>>()
    private val folders = mutableListOf<String?>()
    private val bulk = mutableListOf<Pair<LinkAction, Set<Long>>>()

    private val actions = FolderPageActions(
        onLinkAction = { a, l -> taken += a to l.id },
        onSelectionAction = { a, ids -> bulk += a to ids },
        onOpenFolder = { folders += it },
        onOpenCreators = { taken += LinkAction.OPEN to -1 },
    )

    private fun source(abilities: Set<SourceAbility> = all, list: List<LinkItem> = links, info: MutableStateFlow<SourceInfo?> = MutableStateFlow(SourceInfo("Library", null, null, null))) =
        FakeFolderSource(FolderSourceRef.Library, abilities, info, flowOf(list))

    private fun show(source: FakeFolderSource = source(), path: String = "Cooking", onGone: () -> Unit = {}) {
        rule.setContent { StashistaTheme { FolderPage(source, path, actions, onGone = onGone) } }
        rule.waitForIdle()
    }

    @Test fun showsTheWholeSubtreeProductsAsCardsAndTheRestAsTiles_d24() {
        show()
        rule.onNodeWithText("Products · 2").assertExists()
        rule.onNodeWithText("Links · 3").assertExists()
        rule.onNodeWithText("Knife set").assertExists()
        rule.onNodeWithText("Brownies").assertExists()
    }

    @Test fun anotherFolderOnlyShowsItsOwnLinks_d24() {
        show(path = "Cooking/Desserts")
        rule.onNodeWithText("Links · 1").assertExists()
        rule.onNodeWithText("Products · 2").assertDoesNotExist()
    }

    @Test fun sortsAreNewestOldestAndTitle_d25() {
        val ids = { s: LinkSort -> sortLinks(links, s).map { it.id } }
        assertEquals(listOf(5L, 4L, 3L, 2L, 1L), ids(LinkSort.NEWEST))
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), ids(LinkSort.OLDEST))
        assertEquals(listOf(3L, 2L, 1L, 4L, 5L), ids(LinkSort.TITLE))
        assertEquals(listOf(LinkSort.NEWEST, LinkSort.OLDEST, LinkSort.TITLE), FolderSorts)
    }

    @Test fun subfolderFilterNarrowsAndOpensTheSubfolder_d26() {
        show()
        rule.onNodeWithContentDescription("Subfolder, All").performClick()
        rule.onNodeWithText("Desserts").assertExists()
        rule.onNode(hasText("South Indian") and hasAnyAncestor(isPopup())).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("3 of 5 links").assertExists()
        rule.onNodeWithText("Brownies").assertDoesNotExist()
        rule.onNodeWithText("Open “South Indian”").performClick()
        assertEquals(listOf<String?>("Cooking/South Indian"), folders)
    }

    @Test fun aSubfolderThatGoesFallsBackToAll_d26() {
        val state = FolderPageState(subfolder = "Cooking/Desserts")
        val gone = links.filter { it.folderPath != "Cooking/Desserts" }
        rule.setContent { StashistaTheme { FolderPageContent("Cooking", gone, null, all, state, actions) } }
        rule.waitForIdle()
        assertEquals(null, state.subfolder)
        rule.onNodeWithText("Idli recipe").assertExists()
    }

    @Test fun emptyFilterOffersAllLinksAgain() {
        show(source(list = links.take(3)), "Cooking")
        rule.onNodeWithContentDescription("Subfolder, All").performClick()
        rule.onNode(hasText("Desserts") and hasAnyAncestor(isPopup())).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Idli recipe").assertDoesNotExist()
        rule.onNodeWithText("Brownies").assertExists()
    }

    @Test fun breadcrumbPartsOpenThatFolder_d28() {
        show(path = "Cooking/South Indian")
        rule.onNodeWithText("Cooking").performClick()
        rule.onNodeWithText("Folders").performClick()
        assertEquals(listOf<String?>("Cooking", null), folders)
    }

    @Test fun longPressMenuFollowsTheSourceAbilities_e01() {
        show()
        rule.onNodeWithText("Idli recipe").performTouchInput { longClick() }
        rule.onNodeWithText("Edit title").assertExists()
        rule.onNodeWithText("Move to folder").assertExists()
        rule.onNodeWithText("Open in external browser").performClick()
        assertEquals(listOf(LinkAction.OPEN_EXTERNAL to 1L), taken)
    }

    @Test fun productCardsShowTheCartButtonOnlyWhenTheSourceCanEditLinks() {
        show()
        rule.onAllNodesWithText("Add to cart").assertCountEquals(2)
    }

    @Test fun aReadOnlySourceHasNoCartButton() {
        show(source(setOf(SourceAbility.COPY_OUT, SourceAbility.SHARE)))
        rule.onNodeWithText("Knife set").assertExists()
        rule.onAllNodesWithText("Add to cart").assertCountEquals(0)
    }

    @Test fun aReceivedFolderOffersOnlyCopyOut() {
        show(source(setOf(SourceAbility.COPY_OUT, SourceAbility.SHARE)))
        rule.onNodeWithText("Idli recipe").performTouchInput { longClick() }
        rule.onNodeWithText("Add to my library").assertExists()
        rule.onNodeWithText("Edit title").assertDoesNotExist()
        rule.onNodeWithText("Delete").assertDoesNotExist()
    }

    @Test fun anOnlyTaggedLinkOffersToRemoveTheTag_e01() {
        val tagged = link(9, "Tagged", "Travel").copy(tags = listOf(com.stashista.core.model.LinkTag("Cooking", com.stashista.core.model.TagSource.USER, 0)))
        show(source(list = listOf(tagged)))
        rule.onNodeWithText("Tagged").performTouchInput { longClick() }
        rule.onNodeWithText("Remove from Cooking").assertExists()
    }

    @Test fun selectingTicksLinksAndRunsABulkAction() {
        show()
        rule.onNodeWithText("Select").performClick()
        rule.onNodeWithText("Idli recipe").performClick()
        rule.onNodeWithText("Brownies").performClick()
        rule.onNodeWithText("2 selected").assertExists()
        rule.onNodeWithContentDescription("Delete").performClick()
        assertEquals(emptyList<Any>(), bulk) // asks first
        rule.onNodeWithText("Delete").performClick()
        assertEquals(listOf(LinkAction.DELETE to setOf(1L, 3L)), bulk)
        rule.onNodeWithText("Select").assertExists()
    }

    @Test fun tapOpensWhenNothingIsSelected() {
        show()
        rule.onNodeWithText("Brownies").performClick()
        assertEquals(listOf(LinkAction.OPEN to 3L), taken)
    }

    @Test fun anEmptyFolderSaysSo() {
        show(source(list = emptyList()), "Cooking")
        rule.onNodeWithText("This folder is empty.").assertExists()
    }

    @Test fun aSocialFolderShowsTheUsersCard_d31() {
        val users = FolderNode("Social/Instagram/Users", FolderOrigin.DEFAULT, 0, 0, "instagram", 7)
        rule.setContent {
            StashistaTheme { FolderPageContent("Social/Instagram", listOf(link(1, "Reel", "Social/Instagram")), users, all, FolderPageState(), actions) }
        }
        rule.onNodeWithText("7 creators").assertExists()
        rule.onNodeWithText("Users").performClick()
        assertTrue(taken.isNotEmpty())
    }

    @Test fun leavesWhenTheSourceIsDeleted() {
        val info = MutableStateFlow<SourceInfo?>(SourceInfo("Profile", null, null, null))
        var gone = false
        show(source(info = info), onGone = { gone = true })
        info.value = null
        rule.waitForIdle()
        assertTrue(gone)
    }

    @Test fun leavesWhenTheFolderIsDeleted_d29() {
        var gone = false
        show(source(), "Nowhere", onGone = { gone = true })
        assertTrue(gone)
    }

    @Test fun theMoreMenuFollowsAbilities_d29() {
        assertEquals(
            listOf(FolderPageAction.ORGANIZE, FolderPageAction.SEND_TO_AI, FolderPageAction.NEW_SUBFOLDER, FolderPageAction.RENAME, FolderPageAction.DELETE),
            folderPageActionsFor(all),
        )
        assertEquals(emptyList<FolderPageAction>(), folderPageActionsFor(setOf(SourceAbility.COPY_OUT)))
    }
}
