package com.stashista.core.ui

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.StashistaTheme
import androidx.compose.runtime.CompositionLocalProvider
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.ShareTarget
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeShareSender
import com.stashista.core.model.fake.fakeLink
import kotlinx.coroutines.runBlocking
import com.stashista.core.model.SelectionState
import com.stashista.core.model.SourceAbility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LinkActionsSheetTest {
    @get:Rule val rule = createComposeRule()

    private val all = SourceAbility.entries.toSet()
    private val social = sampleLink()
    private val product = sampleLink(2, "Pressure cooker", "https://www.amazon.in/dp/1", "amazon.in", LinkCategory.PRODUCT, "Shopping")
    private val site = sampleLink(3, "Pan", "https://example.com/pan", "example.com", LinkCategory.WEBSITE, "Websites")

    @Test fun libraryMenuHasEverythingInV12Order_e01() {
        val actions = linkActionsFor(product.copy(inCart = true), all, tag = "Cooking")
        assertEquals(
            listOf(
                LinkAction.OPEN, LinkAction.OPEN_EXTERNAL, LinkAction.SHARE, LinkAction.ADD_TO_PROFILE, LinkAction.SEND_TO_AI,
                LinkAction.MOVE, LinkAction.ADD_TO_FOLDERS, LinkAction.REMOVE_TAG, LinkAction.MOVE_TO_WEBSITES, LinkAction.EDIT_TITLE,
                LinkAction.REPROCESS, LinkAction.REFRESH_PRICE, LinkAction.REMOVE_FROM_CART, LinkAction.MARK_ORDERED,
                LinkAction.REMOVE_FROM_PROFILE, LinkAction.COPY_TO_LIBRARY, LinkAction.DELETE,
            ),
            actions,
        )
    }

    @Test fun moveToProductsIsOffForSocialLinksAndImages_e02() {
        assertFalse(LinkAction.MOVE_TO_PRODUCTS in linkActionsFor(social, all))
        assertFalse(LinkAction.MOVE_TO_PRODUCTS in linkActionsFor(site.copy(isImage = true), all))
        assertTrue(LinkAction.MOVE_TO_PRODUCTS in linkActionsFor(site, all))
    }

    @Test fun aReceivedListOnlyOffersWhatItsAbilitiesAllow() {
        val preview = linkActionsFor(site, setOf(SourceAbility.COPY_OUT))
        assertEquals(listOf(LinkAction.OPEN, LinkAction.OPEN_EXTERNAL, LinkAction.SEND_TO_AI, LinkAction.COPY_TO_LIBRARY), preview)
        assertEquals(listOf(LinkAction.SHARE, LinkAction.ADD_TO_PROFILE, LinkAction.DELETE), selectionActionsFor(setOf(SourceAbility.SHARE, SourceAbility.EDIT_LINKS)))
    }

    @Test fun addToProfileIsOnlyForLinksTheUserOwns() {
        val savedProfileOrPreview = setOf(SourceAbility.COPY_OUT, SourceAbility.SHARE)
        assertTrue(LinkAction.ADD_TO_PROFILE in linkActionsFor(site, all))
        assertFalse(LinkAction.ADD_TO_PROFILE in linkActionsFor(site, savedProfileOrPreview))
        assertFalse(LinkAction.ADD_TO_PROFILE in selectionActionsFor(savedProfileOrPreview))
        // right after Share when Share is there, else after Open in external browser
        assertEquals(LinkAction.ADD_TO_PROFILE, linkActionsFor(site, setOf(SourceAbility.EDIT_LINKS))[2])
    }

    @Test fun shareOpensItsOwnSheetInsteadOfTellingTheScreen() {
        var got: LinkAction? = null
        rule.setContent {
            CompositionLocalProvider(LocalAppServices provides FakeAppServices()) {
                StashistaTheme { LinkActionsSheet(site, listOf(LinkAction.SHARE), { got = it }, {}, {}) }
            }
        }
        rule.onNodeWithText("Share").performClick()
        assertEquals(null, got)
        rule.onNodeWithText("Share plain link").assertExists()
        rule.onNodeWithText("Share").assertDoesNotExist() // the menu row is gone, only the share sheet shows
    }

    @Test fun addToProfileOpensItsOwnSheetAndCreateProfileIsPassedOn() {
        var created = false
        var dismissed = false
        rule.setContent {
            CompositionLocalProvider(LocalAppServices provides FakeAppServices()) {
                StashistaTheme { LinkActionsSheet(site, listOf(LinkAction.ADD_TO_PROFILE), { }, {}, { dismissed = true }, onCreateProfile = { created = true }) }
            }
        }
        rule.onNodeWithText("Add to a collection").performClick()
        rule.onNodeWithText("New collection").performClick()
        assertTrue(created)
        assertTrue(dismissed)
    }

    @Test fun selectionShareSendsOnePlainMessageOfTitleAndAddress_q7() {
        val services = FakeAppServices()
        val ids = runBlocking { listOf("https://a.example/1", "https://b.example/2").map { services.links.save(fakeLink(it, title = "T $it")).id } }
        var action: LinkAction? = null
        rule.setContent {
            CompositionLocalProvider(LocalAppServices provides services) {
                StashistaTheme { SelectionTopBar(SelectionState(ids.toSet()), 2, listOf(LinkAction.SHARE), { action = it }, {}, {}) }
            }
        }
        rule.onNodeWithContentDescription("Share").assertHeightIsAtLeast(48.dp).performClick()
        rule.waitForIdle()
        rule.waitForIdle()
        val (text, subject, target) = (services.sender as FakeShareSender).texts.single()
        assertEquals("T https://a.example/1\nhttps://a.example/1\n\nT https://b.example/2\nhttps://b.example/2", text)
        assertEquals(null, subject)
        assertEquals(ShareTarget.ANY_APP, target)
        assertEquals(null, action)
    }

    @Test fun selectionShareSendsAtMost50Links_q7() {
        val services = FakeAppServices()
        val ids = runBlocking { (1..60).map { services.links.save(fakeLink("https://a.example/$it")).id } }
        rule.setContent {
            CompositionLocalProvider(LocalAppServices provides services) {
                StashistaTheme { SelectionTopBar(SelectionState(ids.toSet()), 60, listOf(LinkAction.SHARE), {}, {}, {}) }
            }
        }
        rule.onNodeWithContentDescription("Share").performClick()
        rule.waitForIdle()
        assertEquals(50, (services.sender as FakeShareSender).texts.single().first.split("\n\n").size)
    }

    @Test fun anOrderOffersRemoveFromOrdersNotTheCart() {
        val actions = linkActionsFor(product.copy(isOrder = true), all)
        assertTrue(LinkAction.REMOVE_FROM_ORDERS in actions)
        assertFalse(LinkAction.ADD_TO_CART in actions || LinkAction.MARK_ORDERED in actions)
    }

    @Test fun rowsAre48dpAndTapReportsTheAction() {
        var got: LinkAction? = null
        rule.setContent { StashistaTheme { LinkActionsContent(site, listOf(LinkAction.OPEN, LinkAction.REMOVE_TAG), "Cooking") { got = it } } }
        rule.onNodeWithText("Open").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(LinkAction.OPEN, got)
        rule.onNodeWithText("Remove from Cooking").assertExists()
    }

    @Test fun deleteAsksFirst_e03() {
        var got: LinkAction? = null
        rule.setContent { StashistaTheme { LinkActionsSheet(site, listOf(LinkAction.DELETE), { got = it }, {}, {}) } }
        rule.onNodeWithText("Delete").performClick()
        assertEquals(null, got)
        rule.onNodeWithText("Delete link?").assertExists()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(null, got)
    }

    @Test fun confirmingTheDeletePanelDeletes() {
        var deleted = false
        rule.setContent { StashistaTheme { DeleteLinkPanel("Pan", { deleted = true }, {}) } }
        rule.onNodeWithText("Delete").performClick()
        assertTrue(deleted)
    }

    @Test fun aBlankTitleIsNotSaved_e05() {
        var saved: String? = null
        rule.setContent { StashistaTheme { EditTitlePanel("Old", { saved = it }, {}) } }
        rule.onNodeWithText("Old").performTextClearance()
        rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onNodeWithText("Title").performTextInput("  New name ")
        rule.onNodeWithText("Save").performClick()
        assertEquals("New name", saved)
    }

    @Test fun selectionBarShowsCountSelectAllAndActions() {
        var all = false
        var action: LinkAction? = null
        rule.setContent {
            StashistaTheme {
                SelectionTopBar(SelectionState(setOf(1, 2)), 5, listOf(LinkAction.DELETE), { action = it }, { all = true }, {})
            }
        }
        rule.onNodeWithText("2 selected").assertExists()
        rule.onNodeWithText("Select all").performClick()
        rule.onNodeWithContentDescription("Delete").assertHeightIsAtLeast(48.dp).performClick()
        rule.onNodeWithText("Delete 2 links?").assertExists()
        assertEquals(null, action)
        rule.onNodeWithText("Delete").performClick()
        rule.onNodeWithContentDescription("Cancel selection").assertExists()
        assertTrue(all)
        assertEquals(LinkAction.DELETE, action)
        assertEquals(setOf(1L, 2L, 3L), SelectionState().selectAll(listOf(1, 2, 3)).selectedIds)
    }

    @Test fun cancellingBulkDeleteKeepsTheLinks() {
        var action: LinkAction? = null
        rule.setContent {
            StashistaTheme {
                SelectionTopBar(SelectionState(setOf(1, 2, 3)), 5, listOf(LinkAction.DELETE), { action = it }, {}, {})
            }
        }
        rule.onNodeWithContentDescription("Delete").performClick()
        rule.onNodeWithText("Delete 3 links?").assertExists()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Delete 3 links?").assertDoesNotExist()
        assertEquals(null, action)
    }
}
