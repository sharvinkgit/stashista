package com.stashista.core.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.FolderNode
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderTree
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.SourceInfo
import com.stashista.core.model.fake.FakeFolderSource
import com.stashista.core.model.FolderSourceRef
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1600dp-mdpi")
class FolderBrowserTest {
    @get:Rule val rule = createComposeRule()

    private fun node(path: String, total: Int, origin: FolderOrigin = FolderOrigin.AUTO) = FolderNode(path, origin, total, total)

    internal val tree = FolderTree(
        listOf(
            node("Cooking", 9), node("Cooking/South Indian", 5),
            node("Social", 16, FolderOrigin.DEFAULT), node("Social/Instagram", 12, FolderOrigin.DEFAULT),
            node("Social/Instagram/Reels", 4), node("Social/YouTube", 4, FolderOrigin.DEFAULT),
            node("Websites", 0, FolderOrigin.DEFAULT),
        ),
        linkCount = 25,
    )

    private val opened = mutableListOf<String>()
    private val acted = mutableListOf<Pair<FolderAction, String>>()
    private val created = mutableListOf<String>()

    private fun show(canEdit: Boolean = true) {
        rule.setContent {
            StashistaTheme {
                val state = rememberFolderBrowserState()
                FolderBrowserContent(
                    tree, state.expanded, state.query, state.showEmpty, canEdit,
                    onToggle = state::toggle,
                    onExpandAll = { state.expanded = expandablePaths(visibleFolders(tree.nodes, state.showEmpty)) },
                    onCollapseAll = { state.expanded = emptySet() },
                    onQuery = { state.query = it }, onShowEmpty = { state.showEmpty = it },
                    onOpen = { opened += it }, onAction = { a, p -> acted += a to p }, onNewFolder = { created += it },
                )
            }
        }
    }

    @Test fun mainRootsComeFirstAndTheSummaryCountsFoldersAndLinks_d18() {
        show()
        rule.onNodeWithText("Social").assertExists().assertHeightIsAtLeast(56.dp)
        rule.onNodeWithText("Cooking").assertExists()
        rule.onNodeWithText("Websites").assertExists()
        rule.onNodeWithText("7 folders · 25 links").assertExists()
    }

    @Test fun eachFolderExpandsAndCollapses_d18() {
        show()
        rule.onNodeWithText("Instagram").assertDoesNotExist()
        rule.onNodeWithContentDescription("Expand Social").performClick()
        rule.onNodeWithText("Instagram").assertExists()
        rule.onNodeWithContentDescription("Collapse Social").performClick()
        rule.onNodeWithText("Instagram").assertDoesNotExist()
    }

    @Test fun expandAllAndCollapseAll_d18() {
        show()
        rule.onNodeWithText("Expand all").performClick()
        rule.onNodeWithText("Reels").assertExists()
        rule.onNodeWithText("South Indian").assertExists()
        rule.onNodeWithText("Collapse all").performClick()
        rule.onNodeWithText("Reels").assertDoesNotExist()
    }

    @Test fun aCollapsedTopFolderPreviewsItsFullestSubfolders_d20() {
        show()
        rule.onNodeWithText("Instagram 12 · YouTube 4").assertExists()
        rule.onNodeWithContentDescription("Expand Social").performClick()
        rule.onNodeWithText("Instagram 12 · YouTube 4").assertDoesNotExist()
    }

    @Test fun emptyFoldersAreHiddenUntilTheSwitchIsOn_d19() {
        show()
        rule.onNodeWithText("Show empty folders").performClick()
        rule.onNodeWithText("Websites").assertExists()
    }

    @Test fun searchListsMatchesWithTheirPath_d21() {
        show()
        rule.onNodeWithText("Search folders").performTextInput("reel")
        rule.onNodeWithText("Reels").assertExists()
        rule.onNodeWithText("Social/Instagram").assertExists()
        rule.onNodeWithText("Cooking").assertDoesNotExist()
    }

    @Test fun searchWithNoMatchOffersToCreateTheFolder_d21() {
        show()
        rule.onNodeWithText("Search folders").performTextInput("flat")
        rule.onNodeWithText("No folder called “flat”").assertExists()
        rule.onNodeWithText("Create “flat”").performClick()
        assertEquals(listOf("flat"), created)
    }

    @Test fun tapOpensAndTheMenuOffersNewRenameMoveDelete_d22() {
        show()
        rule.onNodeWithText("Cooking").performClick()
        assertEquals(listOf("Cooking"), opened)
        rule.onNodeWithContentDescription("Menu for Cooking").performClick()
        listOf("New subfolder", "Rename", "Move", "Delete").forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithText("Move").performClick()
        assertEquals(listOf(FolderAction.MOVE to "Cooking"), acted)
    }

    @Test fun longPressOpensTheSameMenu_d22() {
        show()
        rule.onNodeWithText("Cooking").performTouchInput { longClick() }
        rule.onNodeWithText("Rename").performClick()
        assertEquals(listOf(FolderAction.RENAME to "Cooking"), acted)
    }

    @Test fun aReadOnlySourceHasNoFolderMenu() {
        show(canEdit = false)
        rule.onNodeWithContentDescription("Menu for Cooking").assertDoesNotExist()
        rule.onNodeWithText("Cooking").performTouchInput { longClick() }
        rule.onNodeWithText("Rename").assertDoesNotExist()
    }

    @Test fun anEmptyLibraryShowsNextStep() {
        rule.setContent {
            StashistaTheme {
                FolderBrowserContent(FolderTree(emptyList(), 0), emptySet(), "", false, true, {}, {}, {}, {}, {}, {}, { _, _ -> }, { created += it })
            }
        }
        rule.onNodeWithText("No folders yet").assertExists()
        rule.onNodeWithText("New folder").performClick()
        assertEquals(listOf(""), created)
    }

    @Test fun readsAnyFolderSourceAndEditsOnlyWithTheAbility() {
        val links = listOf(sampleLink(1, folderPath = "Cooking/South"), sampleLink(2, folderPath = "Cooking"))
        fun source(abilities: Set<SourceAbility>) =
            FakeFolderSource(FolderSourceRef.ImportPreview("t"), abilities, flowOf(SourceInfo("Preview", "sana", null, 0)), flowOf(links))
        var readOnly by mutableStateOf(false)
        rule.setContent {
            StashistaTheme {
                FolderBrowser(
                    source(if (readOnly) setOf(SourceAbility.COPY_OUT) else setOf(SourceAbility.EDIT_FOLDERS)),
                    { opened += it }, { a, p -> acted += a to p }, { created += it },
                )
            }
        }
        rule.onNodeWithText("Cooking").assertExists()
        rule.onNodeWithContentDescription("Menu for Cooking").assertExists()
        readOnly = true
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Menu for Cooking").assertDoesNotExist()
    }

    @Test fun leavesWhenTheSourceIsDeleted() {
        val info = MutableStateFlow<SourceInfo?>(SourceInfo("Library", null, null, null))
        val source = FakeFolderSource(FolderSourceRef.Library, emptySet(), info, flowOf(listOf(sampleLink(1, category = LinkCategory.SOCIAL))))
        var gone = false
        rule.setContent { StashistaTheme { FolderBrowser(source, {}, { _, _ -> }, {}, onSourceGone = { gone = true }) } }
        assertTrue(!gone)
        info.value = null
        rule.waitForIdle()
        assertTrue(gone)
    }

    @Test fun openFoldersFollowARename_d23() {
        val state = FolderBrowserState(setOf("Cooking", "Cooking/South Indian"))
        state.followed("Cooking", "Food")
        assertEquals(setOf("Food", "Food/South Indian"), state.expanded)
        state.followed("Food", null)
        assertEquals(emptySet<String>(), state.expanded)
    }
}
