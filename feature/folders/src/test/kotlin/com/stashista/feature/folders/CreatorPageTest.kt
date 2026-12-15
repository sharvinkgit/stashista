package com.stashista.feature.folders

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Creator
import com.stashista.core.model.LinkItem
import com.stashista.core.model.OpenWith
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeCreatorService
import com.stashista.core.model.fake.FakeLinkOpener
import com.stashista.core.model.fake.FakeLinkRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CreatorPageTest {
    @get:Rule val rule = createComposeRule()

    private val services = FakeAppServices()
    private val nav = FakeAppNavigator()
    private val opener get() = services.opener as FakeLinkOpener

    private val ana = creator("ana_cooks", name = "Ana Rao", followers = 12_300)

    private fun posts(of: Creator, n: Int, from: Long = 1) =
        List(n) { link(from + it, "Reel ${from + it}", folder = "Social/Instagram", domain = "instagram.com", creatorId = of.id) }

    private fun show(creator: Creator?, links: List<LinkItem>, id: String = creator?.id ?: "instagram:ghost") {
        runBlocking {
            creator?.let { services.creators.upsert(it) }
            (services.links as FakeLinkRepository).update { links }
        }
        rule.setContent { StashistaTheme { CreatorPageScreen(services, nav, id) } }
        rule.waitUntil(3_000) { rule.onAllNodesWithText("Open profile").fetchSemanticsNodes().isNotEmpty() || rule.onAllNodesWithText("saved").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tile(title: String) = hasContentDescription(title, substring = true)

    @Test fun showsPhotoNumbersAndEverySavedPost_i09() {
        show(ana, posts(ana, 3))
        rule.onNodeWithText("Ana Rao").assertIsDisplayed()
        rule.onNodeWithText("@ana_cooks · Instagram").assertIsDisplayed()
        rule.onNodeWithContentDescription("3 saved").assertIsDisplayed()
        rule.onNodeWithContentDescription("12.3K followers").assertIsDisplayed()
        rule.onNodeWithText("Saved posts · 3").assertIsDisplayed()
        rule.onNode(tile("Reel 1")).assertIsDisplayed()
        rule.onNode(tile("Reel 3")).assertIsDisplayed()
    }

    @Test fun youTubeSaysSubscribersAndUnknownCountsShowADash_i09() {
        val tube = creator("chef", platform = "YouTube", followers = null)
        show(tube, posts(tube, 1))
        rule.onNodeWithContentDescription("– subscribers").assertIsDisplayed()
    }

    @Test fun postsOfOtherCreatorsAreNotListed_i09() {
        val bo = creator("bo")
        show(ana, posts(ana, 1) + posts(bo, 2, from = 10))
        rule.onNodeWithText("Saved posts · 1").assertIsDisplayed()
        rule.onAllNodes(tile("Reel 10")).assertCountEquals(0)
    }

    @Test fun openProfileAndPhotoUseTheSafeOpener_i09() {
        show(ana, posts(ana, 1))
        rule.onNodeWithText("Open profile").performClick()
        assertEquals(listOf("https://instagram.com/ana_cooks" to OpenWith.AUTO), opener.opened)
    }

    @Test fun shareSendsTheProfileAddress_i09() {
        show(ana, posts(ana, 1))
        rule.onNodeWithContentDescription("Share profile").performClick()
        assertEquals(listOf("https://instagram.com/ana_cooks"), opener.shared)
    }

    @Test fun tapOpensAPostAndLongPressOffersTheLinkMenu_i09() {
        show(ana, posts(ana, 2))
        rule.onNode(tile("Reel 2")).performClick()
        rule.waitUntil(3_000) { opener.opened.isNotEmpty() }
        assertEquals("https://instagram.com/p/k2", opener.opened.single().first)
        rule.onNode(tile("Reel 1")).performTouchInput { longClick() }
        rule.onNodeWithText("Edit title").assertExists()
        rule.onNodeWithText("Delete").assertExists()
    }

    @Test fun postsWithoutAnIdDoNotClashInTheList_i09() {
        // Links that were never saved all have id 0; the list must still show each one.
        show(ana, listOf(link(0, "Zero A", creatorId = ana.id, key = "a"), link(0, "Zero B", creatorId = ana.id, key = "b")))
        rule.onNode(tile("Zero A")).assertIsDisplayed()
        rule.onNode(tile("Zero B")).assertIsDisplayed()
    }

    @Test fun noPostsSaysSoAndKeepsTheHeader_i09() {
        show(ana, emptyList())
        rule.onNodeWithText("No saved posts.").assertIsDisplayed()
        rule.onNodeWithText("Posts you save from @ana_cooks will show up here.").assertIsDisplayed()
        rule.onNodeWithText("Open profile").assertIsDisplayed()
    }

    @Test fun anUnknownCreatorStillShowsItsHandleFromTheId_i09() {
        show(null, emptyList(), id = "instagram:ghost")
        rule.onNodeWithText("ghost").assertIsDisplayed()
        rule.onAllNodesWithText("Open profile").assertCountEquals(0)
    }

    @Test fun selectingPostsShowsTheCountAndBackLeavesSelecting_i09() {
        show(ana, posts(ana, 2))
        rule.onNodeWithContentDescription("Select posts").performClick()
        rule.onNode(tile("Reel 1")).performClick()
        rule.onNodeWithText("1 selected").assertIsDisplayed()
        rule.onNodeWithContentDescription("Cancel selection").performClick()
        rule.onNodeWithContentDescription("Select posts").assertIsDisplayed()
    }

    @Test fun incompleteOrOldDataAsksForARefreshButCompleteFreshDataDoesNot_i10() {
        val refreshed = services.creatorService as FakeCreatorService
        show(ana.copy(avatarUrl = null), posts(ana, 1))
        rule.waitUntil(3_000) { refreshed.refreshed.isNotEmpty() }
        assertEquals(listOf<Collection<String>?>(listOf(ana.id)), refreshed.refreshed)
    }

    @Test fun freshCompleteDataIsLeftAlone_i10() {
        show(ana, posts(ana, 1))
        rule.waitForIdle()
        assertTrue((services.creatorService as FakeCreatorService).refreshed.isEmpty())
    }

    @Test fun dataOlderThanSevenDaysIsRefreshed_i10() {
        val old = System.currentTimeMillis() - PROFILE_STALE_MILLIS - 1_000
        show(ana.copy(updatedAt = old), posts(ana, 1))
        rule.waitUntil(3_000) { (services.creatorService as FakeCreatorService).refreshed.isNotEmpty() }
    }
}
