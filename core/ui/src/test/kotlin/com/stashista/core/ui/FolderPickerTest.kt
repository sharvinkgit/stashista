package com.stashista.core.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Failure
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FolderPickerTest {
    @get:Rule val rule = createComposeRule()

    private val folders = listOf("Cooking", "Cooking/South Indian", "Social/Instagram")

    private fun show(multi: Boolean = false, main: String? = null, start: Set<String> = emptySet(), created: MutableList<String> = mutableListOf()): () -> Set<String> {
        var picked by mutableStateOf(start)
        rule.setContent {
            StashistaTheme { FolderPicker(folders, picked, { picked = it }, { created += it }, multi = multi, mainFolder = main) }
        }
        return { picked }
    }

    @Test fun singleChoiceReplacesThePick_e07() {
        val picked = show()
        rule.onNodeWithText("South Indian").assertHeightIsAtLeast(48.dp).performClick()
        rule.onNodeWithText("Instagram").performClick()
        assertEquals(setOf("Social/Instagram"), picked())
    }

    @Test fun parentsOfListedFoldersAppearInTheTree() {
        show()
        rule.onNodeWithText("Social").assertExists()
    }

    @Test fun multiKeepsTheMainFolderFixedAndTicked_e07() {
        val picked = show(multi = true, main = "Cooking", start = setOf("Cooking"))
        rule.onNodeWithText("Main folder").assertExists()
        rule.onNodeWithText("Cooking").assertIsNotEnabled().assertIsOn()
        rule.onNodeWithText("Instagram").performClick()
        assertEquals(setOf("Cooking", "Social/Instagram"), picked())
        rule.onNodeWithText("Instagram").performClick()
        assertEquals(setOf("Cooking"), picked())
    }

    @Test fun filterShowsMatchingPaths() {
        show()
        rule.onNodeWithText("Filter folders").performTextInput("south")
        rule.onNodeWithText("Cooking/South Indian").assertExists()
        rule.onNodeWithText("Instagram").assertDoesNotExist()
    }

    @Test fun newFolderIsCreatedInsideTheSelectedOneAndSelected_e07() {
        val created = mutableListOf<String>()
        val picked = show(start = setOf("Cooking"), created = created)
        rule.onNodeWithText("Cooking").performClick() // tap again: still the chosen one
        rule.onNodeWithText("New folder in Cooking").performTextInput("Desserts")
        rule.onNodeWithText("Create").performClick()
        assertEquals(listOf("Cooking/Desserts"), created)
        assertEquals(setOf("Cooking/Desserts"), picked())
        rule.onNodeWithText("Desserts").assertExists()
    }

    @Test fun anExistingPathIsChosenNotCreatedAgain() {
        val created = mutableListOf<String>()
        val picked = show(created = created)
        rule.onNodeWithText("New folder").performTextInput("cooking")
        rule.onNodeWithText("Create").performClick()
        assertEquals(emptyList<String>(), created)
        assertEquals(setOf("Cooking"), picked())
    }

    @Test fun badNamesAreRefusedWithAReason() {
        assertEquals(Failure.EMPTY_NAME, newFolderPath(null, "  ").second)
        assertEquals(Failure.INVALID_NAME, newFolderPath(null, "???").second)
        assertEquals(Failure.NAME_TOO_LONG, newFolderPath(null, "x".repeat(41)).second)
        assertEquals(Failure.TOO_DEEP, newFolderPath("A/B/C/D", "E/F").second)
        assertEquals("Cooking/Desserts", newFolderPath("Cooking", "desserts").first)
        show()
        rule.onNodeWithText("New folder").performTextInput("   ")
        rule.onNodeWithText("Create").performClick()
        rule.onNodeWithText(org.robolectric.RuntimeEnvironment.getApplication().getString(failureRes(Failure.EMPTY_NAME))).assertExists()
    }
}
