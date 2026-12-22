package com.stashista.feature.folders

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppServices
import com.stashista.core.model.FolderNode
import com.stashista.core.model.OrganizeState
import com.stashista.core.model.FolderRepository
import com.stashista.core.model.fake.FakeFolderRepository
import kotlinx.coroutines.delay
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.FolderTree
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.fake.FakeAiJobs
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkOrganizer
import com.stashista.core.model.fake.FakeLinkRepository
import kotlinx.coroutines.runBlocking
import com.stashista.core.ui.LocalAppServices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FoldersScreenTest {
    @get:Rule val rule = createComposeRule()

    private val nav = FakeAppNavigator()

    private val library = listOf(
        link(1, "Idli recipe", "Cooking/South Indian"),
        link(2, "Dosa batter", "Cooking/South Indian"),
        link(3, "Brownies", "Cooking/Desserts"),
        link(4, "Knife set", "Shopping/Kitchen", LinkCategory.PRODUCT),
    )

    private fun services(vararg make: Pair<String, FolderOrigin> = emptyArray(), links: List<LinkItem> = library): FakeAppServices {
        val services = FakeAppServices()
        runBlocking {
            (services.links as FakeLinkRepository).update { links }
            make.forEach { (path, origin) -> services.folders.ensure(path, origin) }
        }
        return services
    }

    private fun showTab(services: AppServices, waitFor: String = "Show empty folders") {
        show(services) { FoldersScreen(services, nav) }
        rule.waitUntil(3_000) { rule.onAllNodesWithText(waitFor).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun showPage(services: AppServices, path: String) {
        show(services) { FolderPageScreen(services, nav, path) }
        rule.waitUntil(3_000) { rule.onAllNodesWithText("Links · ", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun show(services: AppServices, content: @Composable () -> Unit) {
        rule.setContent { StashistaTheme { CompositionLocalProvider(LocalAppServices provides services, content = content) } }
    }

    private fun await(text: String) {
        rule.waitUntil(3_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private val nameField = hasSetTextAction() and hasText("Folder name")

    private fun folder(name: String) = hasContentDescription(name, substring = true)

    @Test fun showsTheFolderTreeWithLinkCounts_d18() {
        showTab(services())
        rule.onNodeWithText("Folders").assertIsDisplayed()
        rule.onNode(folder("Cooking, 3 links")).assertIsDisplayed()
        rule.onNode(folder("Shopping, 1 link")).assertIsDisplayed()
    }

    @Test fun tapOpensTheFolderPage() {
        showTab(services())
        rule.onNode(folder("Cooking, 3 links")).performClick()
        assertEquals(listOf("openFolders(Library, Cooking)"), nav.calls)
    }

    @Test fun thePageSplitsProductsFromLinksAndNarrowsToASubfolder_d24_d26() {
        val mixed = library + link(5, "Pan", "Cooking", LinkCategory.PRODUCT)
        showPage(services(links = mixed), "Cooking")
        rule.onNodeWithText("Products · 1").assertExists()
        rule.onNodeWithText("Links · 3").assertExists()
        rule.onNodeWithContentDescription("Subfolder, All").performClick()
        rule.onNodeWithText("Desserts (1)").performClick()
        rule.onNodeWithText("Links · 1").assertExists()
        rule.onNodeWithText("Products · 1").assertDoesNotExist()
    }

    @Test fun aUsersFolderOpensTheCreatorListInsteadOfAFolder_i11() {
        val tree = FolderTree(
            listOf(
                FolderNode("Social", FolderOrigin.DEFAULT, 0, 3),
                FolderNode("Social/Instagram", FolderOrigin.DEFAULT, 0, 3),
                FolderNode("Social/Instagram/Users", FolderOrigin.DEFAULT, 0, 3, creatorPlatform = "Instagram", creatorCount = 2),
                // D19: a Users folder without creators stays hidden.
                FolderNode("Social/YouTube/Channels", FolderOrigin.DEFAULT, 0, 0, creatorPlatform = "YouTube", creatorCount = 0),
            ),
            linkCount = 3,
        )
        val services = FakeAppServices(folderSources = FixedTreeSources(tree))
        showTab(services)
        rule.onAllNodesWithText("Channels").assertCountEquals(0)
        rule.onNodeWithContentDescription("Expand Social").performClick()
        rule.onNodeWithContentDescription("Expand Instagram").performClick()
        rule.onNode(folder("Users, 3 links")).performClick()
        assertEquals(listOf("openCreators(Instagram)"), nav.calls)
    }

    @Test fun newFolderFromTheHeaderCreatesItAndSaysSo_d10_d17() {
        val services = services()
        showTab(services)
        rule.onNodeWithContentDescription("New folder").performClick()
        rule.onNode(nameField).performTextReplacement("Gardening")
        rule.onNodeWithText("Create").performClick()
        rule.waitUntil(3_000) { rule.onAllNodesWithText("Created “Gardening”").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(runBlocking { services.folders.paths() }.any { it.equals("Gardening", true) })
    }

    @Test fun aBadNameIsRefusedInsideTheDialog_d16() {
        showTab(services())
        rule.onNodeWithContentDescription("New folder").performClick()
        rule.onNode(nameField).performTextReplacement("a/b")
        rule.onNodeWithText("Create").performClick()
        rule.onNodeWithText("A name can't contain “/”. Create a subfolder instead.").assertIsDisplayed()
    }

    @Test fun theRenameDialogSurvivesRotationAndSaysRenamed_d17() {
        val services = services("Cooking/Desserts" to FolderOrigin.USER)
        val rotation = StateRestorationTester(rule)
        rotation.setContent { StashistaTheme { CompositionLocalProvider(LocalAppServices provides services) { FoldersScreen(services, nav) } } }
        await("Show empty folders")
        rule.onNodeWithContentDescription("Expand Cooking").performClick()
        rule.onNodeWithContentDescription("Menu for Desserts").performClick()
        rule.onNodeWithText("Rename").performClick()
        rotation.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Rename folder").assertExists() // still open, on the same folder
        rule.onNode(nameField).performTextReplacement("Sweets")
        rule.onNodeWithText("Rename").performClick()
        await("Renamed to “Sweets”")
    }

    @Test fun deleteAsksFirstThenRemovesTheFolderKeepingLinks_d13_d15() {
        val services = services("Cooking/Desserts" to FolderOrigin.USER)
        showTab(services)
        rule.onNodeWithContentDescription("Expand Cooking").performClick()
        rule.onNodeWithContentDescription("Menu for Desserts").performClick()
        rule.onNodeWithText("Delete").performClick()
        rule.onNodeWithText("Delete folder").performClick()
        rule.waitUntil(3_000) { rule.onAllNodesWithText("Deleted “Desserts”").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("Cooking", runBlocking { services.links.get(3) }!!.folderPath)
    }

    @Test fun theQuestionIsShownBeforeAnyAiCall_j08() {
        val services = services()
        val organizer = services.organizer as FakeLinkOrganizer
        (services.ai as FakeAiJobs).ready.value = true
        showTab(services)
        rule.onNodeWithContentDescription("Tidy up all links").performClick()
        await("4 links will be sent to Groq.")
        assertTrue(organizer.organized.isEmpty() && (services.ai as FakeAiJobs).runs.isEmpty())
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()
        assertTrue(organizer.organized.isEmpty())
        rule.onNodeWithContentDescription("Tidy up all links").performClick()
        await("Sort with AI")
        rule.onNodeWithText("Sort with AI").performClick()
        assertEquals(listOf<String?>(null), organizer.organized)
        assertEquals(true, organizer.usedAi)
        rule.onNodeWithContentDescription("Tidy up all links").performClick()
        await("Sort on this phone")
        rule.onNodeWithText("Sort on this phone").performClick()
        assertEquals(false, organizer.usedAi)
    }

    @Test fun sendToAiAsksFirst_j09() {
        val services = services()
        val organizer = services.organizer as FakeLinkOrganizer
        (services.ai as FakeAiJobs).ready.value = true
        showPage(services, "Cooking")
        rule.onNodeWithContentDescription("Folder menu").performClick()
        rule.onNodeWithText("Send folder to AI").performClick()
        await("3 links will be sent to Groq.")
        assertTrue(organizer.sentToAi.isEmpty())
        rule.onNodeWithText("Sort with AI").performClick()
        assertEquals(1, organizer.sentToAi.size)
    }

    @Test fun tidyUpWithAiOffSortsOnThePhoneAfterAsking_j08() {
        val services = services()
        showTab(services)
        rule.onNodeWithContentDescription("Tidy up all links").performClick()
        await("Sort on this phone")
        assertTrue((services.organizer as FakeLinkOrganizer).organized.isEmpty())
        rule.onNodeWithText("Sort on this phone").performClick()
        assertEquals(listOf<String?>(null), (services.organizer as FakeLinkOrganizer).organized)
    }

    @Test fun aFinishedOrganizeRunSaysWhatItDid_j08() {
        val services = services()
        showTab(services)
        val organizer = services.organizer as FakeLinkOrganizer
        organizer.state.value = OrganizeState(running = true, done = 1, total = 4)
        rule.waitUntil(3_000) { rule.onAllNodesWithText("Sorting 1 of 4 links").fetchSemanticsNodes().isNotEmpty() }
        organizer.state.value = OrganizeState(running = false, done = 4, total = 4, placed = 2)
        rule.waitUntil(3_000) { rule.onAllNodesWithText("Sorted with rules: 2 links added to existing folders").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun anOrganizeRunWithNothingToDoSaysSo_j08() {
        val services = services()
        showPage(services, "Cooking")
        val organizer = services.organizer as FakeLinkOrganizer
        organizer.state.value = OrganizeState(running = true)
        rule.waitForIdle()
        organizer.state.value = OrganizeState(running = false, total = 0)
        rule.waitUntil(3_000) { rule.onAllNodesWithText("Already well sorted – no new links").fetchSemanticsNodes().isNotEmpty() }
    }

    // ---- the folder page screen ----

    /** A real database commits, the tree flow tells its collectors, and only then does `rename` return. */
    private class SlowAnswer(private val real: FolderRepository) : FolderRepository by real {
        override suspend fun rename(path: String, newName: String) = real.rename(path, newName).also { delay(500) }
    }

    @Test fun renamingTheOpenFolderStaysOnThePageUnderTheNewName_d29() {
        val fake = FakeAppServices()
        val services = FakeAppServices(links = fake.links, folders = SlowAnswer(FakeFolderRepository(fake.links as FakeLinkRepository)))
        runBlocking {
            (services.links as FakeLinkRepository).update { library }
            services.folders.ensure("Cooking", FolderOrigin.USER)
        }
        showPage(services, "Cooking")
        rule.onNodeWithContentDescription("Folder menu").performClick()
        rule.onNodeWithText("Rename").performClick()
        rule.onNode(nameField).performTextReplacement("Recipes")
        rule.onNodeWithText("Rename", useUnmergedTree = false).performClick()
        rule.waitUntil(3_000) { rule.onAllNodesWithText("Renamed to “Recipes”").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        // It did not leave, and the page lists the links under the new path.
        assertFalse(nav.calls.contains("back"))
        rule.onAllNodesWithText("Recipes").assertCountAtLeast(1)
        rule.onNodeWithText("Links · 3").assertIsDisplayed()
    }

    @Test fun deletingTheOpenFolderLeavesOnce_d29() {
        val services = services("Cooking" to FolderOrigin.USER)
        showPage(services, "Cooking")
        rule.onNodeWithContentDescription("Folder menu").performClick()
        rule.onNodeWithText("Delete").performClick()
        rule.onNodeWithText("Delete folder").performClick()
        rule.waitUntil(3_000) { nav.calls.contains("back") }
        rule.waitForIdle()
        assertEquals(listOf("back"), nav.calls)
    }

    @Test fun aFolderThatVanishesElsewhereClosesThePage_d29() {
        val services = services("Cooking" to FolderOrigin.USER)
        showPage(services, "Cooking")
        runBlocking { services.folders.delete("Cooking", com.stashista.core.model.FolderDeleteMode.DELETE_LINKS) }
        rule.waitUntil(3_000) { nav.calls.contains("back") }
        assertEquals(listOf("back"), nav.calls)
    }

    @Test fun breadcrumbFoldersGoesToTheTab() {
        showPage(services(), "Cooking")
        rule.onNodeWithText("Folders").performClick()
        assertEquals(listOf("openTab(FOLDERS)"), nav.calls)
    }

    @Test fun sendToAiWithAiOffSaysHowToTurnItOn_j09() {
        val services = services()
        showPage(services, "Cooking")
        rule.onNodeWithContentDescription("Folder menu").performClick()
        rule.onNodeWithText("Send folder to AI").performClick()
        rule.waitUntil(3_000) { rule.onAllNodesWithText("Turn on AI mode and add an API key in Settings first.").fetchSemanticsNodes().isNotEmpty() }
        assertTrue((services.organizer as FakeLinkOrganizer).sentToAi.isEmpty())
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCountAtLeast(n: Int) {
        assertTrue(fetchSemanticsNodes().size >= n)
    }
}
