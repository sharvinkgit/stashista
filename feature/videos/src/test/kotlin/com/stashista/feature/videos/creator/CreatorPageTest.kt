package com.stashista.feature.videos.creator

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Creator
import com.stashista.core.model.CreatorSite
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.MatchStrength
import com.stashista.core.model.OpenWith
import com.stashista.core.model.Outcome
import com.stashista.core.model.SiteKind
import com.stashista.core.model.fake.FakeAppNavigator
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeCreatorService
import com.stashista.core.model.fake.FakeLinkOpener
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.ui.LocalAppServices
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h2000dp")
class CreatorPageTest {
    @get:Rule val rule = createComposeRule()

    private val services = FakeAppServices()
    private val opener get() = services.opener as FakeLinkOpener
    private val refresher get() = services.creatorService as FakeCreatorService

    private fun creator(handle: String, platform: String, followers: Long? = 10, avatar: String? = "https://img.example/a.jpg") =
        Creator(
            "${platform.lowercase()}:$handle", platform, handle, "Ana Rao", "https://example.com/$handle",
            avatarUrl = avatar, followers = followers, updatedAt = System.currentTimeMillis(),
        )

    private val insta = creator("ana_cooks", "Instagram")
    private val tube = creator("anacooks", "YouTube")

    private fun show(vararg creators: Creator, id: String = creators.first().id) {
        runBlocking {
            creators.forEach { services.creators.upsert(it) }
            (services.links as FakeLinkRepository).update {
                creators.mapIndexed { i, c ->
                    LinkItem(
                        id = i + 1L, url = "https://example.com/v/$i", canonicalKey = "k$i", title = "Video $i", domain = "example.com",
                        category = LinkCategory.SOCIAL, folderPath = "Social/${c.platform}/Food", socialApp = c.platform, creatorId = c.id,
                        createdAt = 100L - i, updatedAt = 1,
                    )
                }
            }
        }
        rule.setContent {
            StashistaTheme { CompositionLocalProvider(LocalAppServices provides services) { CreatorProfileScreen(services, FakeAppNavigator(), id) } }
        }
        await("You save")
    }

    private fun await(text: String) =
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun gone(text: String) =
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }

    private fun tap(text: String) = rule.onNodeWithText(text).performClick()

    private fun person(c: Creator) = runBlocking { services.creators.get(c.id)!!.personId }

    private fun openQuestions() = runBlocking { services.creators.observeOpenMatches().first() }

    private fun ask() = runBlocking { services.creators.suggestMatch(insta.id, tube.id, MatchStrength.STRONG) }

    private fun showBoth() {
        runBlocking { services.creators.upsert(tube) }
        show(insta)
    }

    @Test fun yesJoinsAndIsNotAskedAgain() {
        ask()
        showBoth()
        await("Same creator?")
        rule.onNodeWithText("One of these profiles links to the other.").assertExists()
        tap("Yes")
        gone("Same creator?")
        assertEquals(person(insta), person(tube))
        ask()
        assertTrue(openQuestions().isEmpty())
    }

    @Test fun noIsRemembered() {
        ask()
        showBoth()
        await("Same creator?")
        tap("No")
        gone("Same creator?")
        assertNull(person(insta))
        ask()
        assertTrue(openQuestions().isEmpty())
    }

    @Test fun joinByHandThenSeparateAsks() {
        showBoth()
        rule.onNodeWithContentDescription("Creator options").performClick()
        rule.onAllNodesWithText("Separate").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        tap("Join with another creator")
        tap("Ana Rao (@anacooks) on YouTube")
        // One page with both apps.
        await("YouTube · 10 subscribers")
        assertEquals(person(insta), person(tube))

        rule.onNodeWithContentDescription("Creator options").performClick()
        tap("Separate")
        tap("Ana Rao (@anacooks) on YouTube")
        assertEquals(person(insta), person(tube)) // nothing happens before the answer
        tap("Yes, separate")
        gone("YouTube · 10 subscribers")
        assertNull(person(tube))
    }

    @Test fun handlesShowWhereTheyDifferFromTheName() {
        show(insta)
        rule.onNodeWithText("@ana_cooks").assertExists()
    }

    @Test fun websitesOpenSafelyAndOnlyOwnOnesCanBeRemoved() {
        runBlocking {
            services.creators.putSites(
                insta.id,
                listOf(
                    CreatorSite(0, insta.id, "https://shop.example/", "shop.example", SiteKind.SHOP, false),
                    CreatorSite(0, insta.id, "https://mine.example/", "mine.example", SiteKind.POPULAR, true),
                ),
            )
        }
        show(insta)
        await("shop.example")
        tap("shop.example")
        assertEquals(listOf("https://shop.example/" to OpenWith.AUTO), opener.opened)
        rule.onAllNodesWithText("Remove shop.example").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        rule.onNodeWithContentDescription("Remove mine.example").performClick()
        gone("mine.example")
    }

    @Test fun aRefusedWebsiteStaysInTheSheetWithTheReason() {
        refresher.addSiteResult = Outcome.Failed(Failure.SITE_BLOCKED)
        show(insta)
        tap("Add website")
        rule.onNode(hasSetTextAction()).performTextReplacement("https://bad.example")
        tap("Add")
        await("does not show this site.")
    }

    @Test fun anAcceptedWebsiteClosesTheSheet() {
        show(insta)
        tap("Add website")
        rule.onNode(hasSetTextAction()).performTextReplacement("https://good.example")
        tap("Add")
        gone("Web address")
    }

    // Restored from the old creator page (commit 3e9cbe3).
    @Test fun profileAndShareUseTheSafeOpener_i09() {
        show(insta)
        rule.onNodeWithText("More on Instagram").performScrollTo().performClick()
        tap("Share")
        assertEquals(listOf(insta.profileUrl to OpenWith.AUTO), opener.opened)
        assertEquals(listOf(insta.profileUrl), opener.shared)
    }

    @Test fun freshCompleteDataIsLeftAlone_i10() {
        show(insta)
        rule.waitForIdle()
        assertTrue(refresher.refreshed.isEmpty())
    }

    @Test fun missingPhotoAsksForARefresh_i10() {
        show(insta.copy(avatarUrl = null))
        rule.waitUntil(5_000) { refresher.refreshed.isNotEmpty() }
        assertEquals(listOf<Collection<String>?>(listOf(insta.id)), refresher.refreshed)
    }

    @Test fun dataOlderThanSevenDaysIsRefreshed_i10() {
        show(insta.copy(updatedAt = System.currentTimeMillis() - PROFILE_STALE_MILLIS - 1_000))
        rule.waitUntil(5_000) { refresher.refreshed.isNotEmpty() }
    }
}
