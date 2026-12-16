package com.stashista.core.ui

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.FolderDeleteImpact
import com.stashista.core.model.FolderDeleteMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FolderDialogsTest {
    @get:Rule val rule = createComposeRule()

    @Test fun nameRules_d16() {
        val sibs = listOf("Cooking", "Travel")
        assertEquals(FolderNameError.EMPTY, validateFolderName("  ", sibs))
        assertEquals(FolderNameError.SLASH, validateFolderName("a/b", sibs))
        assertEquals(FolderNameError.TOO_LONG, validateFolderName("x".repeat(41), sibs))
        assertEquals(FolderNameError.INVALID, validateFolderName("???", sibs))
        assertEquals(FolderNameError.EXISTS, validateFolderName(" cooking ", sibs))
        assertNull(validateFolderName("Baking", sibs))
        // Renaming "Travel" to its own name in other letters is a change, not a duplicate.
        assertNull(validateFolderName("TRAVEL", sibs, current = "Travel"))
    }

    @Test fun duplicateIsRefusedAndShowsTheReason() {
        var made: String? = null
        rule.setContent { StashistaTheme { FolderNamePanel("Cooking", listOf("Soups"), { made = it }, {}) } }
        rule.onNodeWithText("Inside Cooking").assertExists()
        rule.onNodeWithText("Folder name").performTextInput("soups")
        rule.onNodeWithText("Create").performClick()
        rule.onNodeWithText("There is already a folder with that name here.").assertExists()
        assertNull(made)
        rule.onNodeWithText("Folder name").performTextClearance()
        rule.onNodeWithText("Folder name").performTextInput("Stews")
        rule.onNodeWithText("Create").performClick()
        assertEquals("Stews", made)
    }

    @Test fun slashPointsToSubfolders() {
        rule.setContent { StashistaTheme { FolderNamePanel(null, emptyList(), {}, {}) } }
        rule.onNodeWithText("At the top level").assertExists()
        rule.onNodeWithText("Folder name").performTextInput("a/b")
        rule.onNodeWithText("Create").performClick()
        rule.onNodeWithText("A name can't contain “/”. Create a subfolder instead.").assertExists()
    }

    @Test fun renameStartsWithTheNameAndSaysRename() {
        var made: String? = null
        rule.setContent { StashistaTheme { FolderNamePanel(null, listOf("Soups"), { made = it }, {}, initial = "Soups") } }
        rule.onNodeWithText("Rename folder").assertExists()
        rule.onNodeWithText("Soups").assertExists()
        rule.onNodeWithText("Rename").performClick()
        assertEquals("Soups", made)
    }

    @Test fun deleteShowsDistinctCountsAndTagOnlyLinksApart_d15_fix21() {
        var mode: FolderDeleteMode? = null
        rule.setContent { StashistaTheme { FolderDeletePanel("Cooking/South", FolderDeleteImpact(2, 12, 4), { mode = it }, {}) } }
        rule.onNodeWithText("Delete “South”?").assertExists()
        rule.onNodeWithText("Holds 2 subfolders and 12 links saved here.").assertExists()
        rule.onNodeWithText("4 more links are only tagged here. They keep their own folders and lose this tag.").assertExists()
        rule.onNodeWithText("Keep the links").assertIsSelected()
        rule.onNodeWithText("Delete folder").performClick()
        assertEquals(FolderDeleteMode.MOVE_LINKS_TO_PARENT, mode)
        rule.onNodeWithText("Delete the links too").performClick().assertIsSelected()
        rule.onNodeWithText("Keep the links").assertIsNotSelected()
        rule.onNodeWithText("Deletes 12 links for good.").assertExists()
        rule.onNodeWithText("Delete folder").performClick()
        assertEquals(FolderDeleteMode.DELETE_LINKS, mode)
    }

    @Test fun anEmptyFolderHasNoChoice() {
        rule.setContent { StashistaTheme { FolderDeletePanel("Cooking", FolderDeleteImpact(0, 0, 0), {}, {}) } }
        rule.onNodeWithText("This folder is empty.").assertExists()
        rule.onNodeWithText("Keep the links").assertDoesNotExist()
    }
}
