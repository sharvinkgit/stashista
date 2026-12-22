package com.stashista.core.ui.share

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.LinkPayloadCodec
import com.stashista.core.model.Outcome
import com.stashista.core.model.Failure
import com.stashista.core.model.ShareConfig
import com.stashista.core.model.ShareTarget
import com.stashista.core.model.SharedLink
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkOpener
import com.stashista.core.model.fake.FakeLinkPayloadCodec
import com.stashista.core.model.fake.FakeShareSender
import com.stashista.core.ui.LocalAppServices
import com.stashista.core.ui.sampleLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ShareLinkSheetTest {
    @get:Rule val rule = createComposeRule()

    private val link = sampleLink(7, "Idli that stays soft", "https://www.instagram.com/p/abc123/")
    private val flagged = sampleLink(8, "Shared document", "https://example.com/doc?token=abc123")
    private val sender = FakeShareSender()
    private val opener = FakeLinkOpener()
    private var dismissed = 0

    private fun show(shown: com.stashista.core.model.LinkItem = link, codec: LinkPayloadCodec = FakeLinkPayloadCodec()) {
        val services = FakeAppServices(linkCodec = codec, sender = sender, opener = opener)
        rule.setContent {
            CompositionLocalProvider(LocalAppServices provides services) { StashistaTheme { ShareLinkSheet(shown, { dismissed++  }, pageOnline = true) } }
        }
    }

    @Test fun whatsAppIsHiddenWithoutWhatsApp() {
        sender.hasWhatsApp = false
        show()
        rule.onNodeWithText("WhatsApp").assertDoesNotExist()
        rule.onNodeWithText("More apps").assertExists()
        sender.hasWhatsApp = true
    }

    @Test fun theTextSentIsTitleNewLinePrefixAndPayload() {
        show()
        rule.onNodeWithText("WhatsApp").performClick()
        val (text, _, target) = sender.texts.single()
        assertEquals("Idli that stays soft\n" + ShareConfig.LINK_PREFIX + "fake-0", text)
        assertEquals(ShareTarget.WHATSAPP, target)
        assertEquals(1, dismissed)
    }

    @Test fun moreAppsSendsToAnyApp() {
        show()
        rule.onNodeWithText("More apps").performClick()
        assertEquals(ShareTarget.ANY_APP, sender.texts.single().third)
    }

    @Test fun aFlaggedLinkNeedsTheTickBeforeEitherStashistaButton() {
        show(shown = flagged)
        rule.onNodeWithText("This link may contain a private code. Share anyway?").assertExists()
        rule.onNodeWithText("WhatsApp").assertIsNotEnabled()
        rule.onNodeWithText("More apps").assertIsNotEnabled()
        rule.onNodeWithText("Share plain link").assertIsEnabled()
        rule.onNodeWithText("Share anyway").performClick()
        rule.onNodeWithText("WhatsApp").assertIsEnabled()
        rule.onNodeWithText("More apps").assertIsEnabled().performClick()
        assertEquals(1, sender.texts.size)
    }

    @Test fun aTooLongLinkOffersOnlyThePlainShare() {
        show(codec = object : LinkPayloadCodec {
            override fun encode(link: SharedLink): String? = null
            override fun decode(payload: String) = FakeLinkPayloadCodec().decode(payload)
        })
        rule.onNodeWithText("WhatsApp").assertDoesNotExist()
        rule.onNodeWithText("More apps").assertDoesNotExist()
        rule.onNodeWithText("This link is too long to open in the app. You can still share the plain link.").assertExists()
        rule.onNodeWithText("Share plain link").performClick()
        assertEquals(listOf(link.url), opener.shared)
        assertTrue(sender.texts.isEmpty())
    }

    @Test fun noAppToShareWithShowsAMessageAndStaysOpen() {
        sender.result = Outcome.Failed(Failure.NOT_FOUND)
        show()
        rule.onNodeWithText("More apps").performClick()
        rule.onNodeWithText("No app available to share").assertExists()
        assertEquals(0, dismissed)
        assertFalse(sender.texts.isEmpty())
    }
}
