package com.stashista.feature.folders

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.ui.LocalAppServices
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FoldersMenuTest {
    @get:Rule val rule = createComposeRule()

    private val services = FakeAppServices()
    private val nav = FakeAppNavigator()

    private fun openMenu(collections: Int) {
        runBlocking { repeat(collections) { services.profiles.create("Set $it", "", null) } }
        rule.setContent { StashistaTheme { CompositionLocalProvider(LocalAppServices provides services) { FoldersScreen(services, nav) } } }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Sharing and collections").performClick()
    }

    private fun shown(text: String, yes: Boolean) = rule.onAllNodesWithText(text).assertCountEquals(if (yes) 1 else 0)

    private fun tap(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()

    @Test fun withNoCollectionsMyCollectionsIsHidden() {
        openMenu(0)
        shown("New collection", true)
        shown("My collections", false)
        tap("Share all links")
        assertEquals(listOf("openShare(Library)"), nav.calls)
    }

    @Test fun withOneCollectionBothShow() {
        openMenu(1)
        shown("New collection", true)
        tap("My collections")
        assertEquals(listOf("openProfiles(false)"), nav.calls)
    }

    @Test fun withThreeCollectionsNoNewOne() {
        openMenu(3)
        shown("New collection", false)
        tap("Received collections")
        assertEquals(listOf("openProfiles(true)"), nav.calls)
    }

    @Test fun newCollectionOpensTheEditor() {
        openMenu(0)
        tap("New collection")
        assertEquals(listOf("editProfile(null)"), nav.calls)
    }

    // Restored from CreatorsViewModelTest (commit 3e9cbe3): this logic stayed in Folders.
    @Test fun theFirstThreeCreatorPhotosGoToTheUsersCard_d31() = runBlocking {
        val people = listOf(creator("ana", followers = 3_000_000), creator("bo", followers = 1_000), creator("cy", followers = 50_000), creator("di", followers = 20))
        people.forEach { services.creators.upsert(it) }
        (services.links as FakeLinkRepository).update { people.mapIndexed { i, c -> link(i + 1L, "P$i", creatorId = c.id) } }
        val vm = FoldersViewModel(services)
        assertEquals(
            listOf("https://img.example/ana.jpg", "https://img.example/cy.jpg", "https://img.example/bo.jpg"),
            vm.creatorImages("Instagram").first(),
        )
        assertEquals(emptyList<String?>(), vm.creatorImages("YouTube").first())
    }

    @Test fun anOpenPageFollowsARenameOfItselfOrAnyFolderAbove_d29() {
        assertEquals("Recipes", followRename("Cooking", "Cooking", "Recipes"))
        assertEquals("Recipes/Desserts/Cakes", followRename("Cooking/Desserts/Cakes", "cooking", "Recipes"))
        assertEquals("Cooking/Desserts", followRename("Cooking/Desserts", "Cook", "Recipes"))
        assertEquals("Cooking/Desserts", followRename("Cooking/Desserts", "Cooking/Dessert", "X"))
    }
}
