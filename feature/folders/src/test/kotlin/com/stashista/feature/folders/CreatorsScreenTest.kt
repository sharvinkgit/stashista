package com.stashista.feature.folders

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.LinkItem
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeCreatorService
import com.stashista.core.model.fake.FakeLinkRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CreatorsScreenTest {
    @get:Rule val rule = createComposeRule()

    private val services = FakeAppServices()
    private val nav = FakeAppNavigator()

    private fun links(vararg owner: Pair<String, Int>): List<LinkItem> {
        var id = 0L
        return owner.flatMap { (creatorId, n) -> List(n) { link(++id, "Post $id", creatorId = creatorId, domain = "instagram.com") } }
    }

    private fun show(platform: String = "Instagram", creators: List<com.stashista.core.model.Creator>, links: List<LinkItem>) {
        runBlocking {
            creators.forEach { services.creators.upsert(it) }
            (services.links as FakeLinkRepository).update { links }
        }
        rule.setContent { StashistaTheme { CreatorsScreen(services, nav, platform) } }
        // The list arrives a moment after the first frame.
        rule.waitUntil(3_000) {
            rule.onAllNodesWithText("Search by handle or name").fetchSemanticsNodes().isNotEmpty() ||
                rule.onAllNodesWithText("No creators yet.").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun row(handle: String) = hasContentDescription(handle, substring = true)

    private val ana = creator("ana_cooks", name = "Ana Rao", followers = 12_300)
    private val bo = creator("bo", followers = 900)
    private val quiet = creator("quiet")
    private val tube = creator("chef", platform = "YouTube", followers = 5_000_000)

    @Test fun listsOnlyCreatorsOfThePlatformThatHaveSavedLinks_i06() {
        show(creators = listOf(ana, bo, quiet, tube), links = links(ana.id to 3, bo.id to 1, tube.id to 2))
        rule.onNode(row("ana_cooks")).assertIsDisplayed()
        rule.onNode(row("bo")).assertIsDisplayed()
        rule.onAllNodes(row("quiet")).assertCountEquals(0)
        rule.onAllNodes(row("chef")).assertCountEquals(0)
        rule.onNodeWithText("Instagram users").assertIsDisplayed()
        rule.onNodeWithText("2 creators").assertIsDisplayed()
    }

    @Test fun rowShowsNameFollowersAndSavedCount_i06() {
        show(creators = listOf(ana, bo), links = links(ana.id to 3, bo.id to 1))
        rule.onNodeWithText("Ana Rao").assertIsDisplayed()
        rule.onNodeWithText("12.3K followers · 3 saved").assertIsDisplayed()
        rule.onNodeWithText("900 followers · 1 saved").assertIsDisplayed()
        // One spoken sentence per row.
        rule.onNodeWithContentDescription("ana_cooks, Ana Rao, 12.3K followers · 3 saved").assertExists()
    }

    @Test fun youTubeIsCalledChannels_i06() {
        show("YouTube", listOf(ana, tube), links(tube.id to 1))
        rule.onNodeWithText("YouTube channels").assertIsDisplayed()
        rule.onNode(row("chef")).assertIsDisplayed()
    }

    @Test fun tapOpensTheCreatorPage_i09() {
        show(creators = listOf(ana), links = links(ana.id to 1))
        rule.onNode(row("ana_cooks")).performClick()
        assertEquals(listOf("openCreator(instagram:ana_cooks)"), nav.calls)
    }

    @Test fun searchByHandleOrNameThenClear_i07() {
        show(creators = listOf(ana, bo), links = links(ana.id to 1, bo.id to 1))
        rule.onNodeWithText("Search by handle or name").performTextInput("rao")
        rule.waitUntil(3_000) { rule.onAllNodes(row("bo, ")).fetchSemanticsNodes().isEmpty() }
        rule.onNode(row("ana_cooks")).assertIsDisplayed()
        rule.onNode(hasSetTextAction()).performTextInput("zzz")
        rule.waitUntil(3_000) { rule.onAllNodesWithText("No matching creators.").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Clear search").performClick()
        rule.waitUntil(3_000) { rule.onAllNodes(row("bo, ")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun sortMenuChangesTheOrder_i07() {
        show(creators = listOf(ana, bo), links = links(ana.id to 1, bo.id to 5))
        fun first() = rule.onAllNodes(hasContentDescription(" · ", substring = true))
            .fetchSemanticsNodes().first().config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].first()
        assertTrue(first().startsWith("ana_cooks"))
        rule.onNodeWithContentDescription("Sort, Most followers").performClick()
        rule.onNodeWithText("Most saved").performClick()
        rule.waitForIdle()
        assertTrue(first().startsWith("bo"))
    }

    @Test fun followerSliderOpensAndItsLabelIsSpoken_i08() {
        show(creators = listOf(ana, bo), links = links(ana.id to 1, bo.id to 1))
        rule.onNodeWithText("Followers").performClick()
        rule.onNodeWithText("Any number of followers").assertIsDisplayed()
    }

    @Test fun noSliderButtonWhenNoCountIsKnown_i08() {
        show(creators = listOf(quiet), links = links(quiet.id to 1))
        rule.onAllNodesWithText("Followers").assertCountEquals(0)
    }

    @Test fun emptyListExplainsWhatToDo_i06() {
        show(creators = emptyList(), links = emptyList())
        rule.onNodeWithText("No creators yet.").assertIsDisplayed()
        rule.onNodeWithText("Save a post and the person who made it appears here.").assertIsDisplayed()
    }

    @Test fun openingTheListAsksForABackgroundRefreshWithoutAi_i04() {
        show(creators = listOf(ana), links = links(ana.id to 1))
        assertEquals(listOf<Collection<String>?>(null), (services.creatorService as FakeCreatorService).refreshed)
    }

    @Test fun backButtonGoesBack() {
        show(creators = listOf(ana), links = links(ana.id to 1))
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(listOf("back"), nav.calls)
    }
}
