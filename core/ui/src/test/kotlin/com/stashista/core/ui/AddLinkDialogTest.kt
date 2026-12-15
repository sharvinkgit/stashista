package com.stashista.core.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.stashista.core.designsystem.StashistaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AddLinkDialogTest {
    @get:Rule val rule = createComposeRule()

    private var added: Pair<String, String?>? = null

    private fun show(clipboardHasText: Boolean = true, clip: () -> String? = { null }) =
        rule.setContent { StashistaTheme { AddLinkPanel(clipboardHasText, clip, { u, t -> added = u to t }, {}) } }

    @Test fun typedTextIsCheckedByUrlSafety() {
        assertEquals("https://example.com/a", typedLink(" https://example.com/a "))
        assertEquals("https://example.com/", typedLink("example.com"))
        assertNull(typedLink("javascript:alert(1)"))
        assertNull(typedLink("ftp://example.com/x"))
        assertNull(typedLink("https://user:pw@example.com/"))
        assertNull(typedLink("not a link"))
        assertNull(typedLink(""))
    }

    @Test fun emptyAndInvalidHaveClearText_a25() {
        show()
        rule.onNodeWithText("Add").performClick()
        rule.onNodeWithText("Enter a link").assertExists()
        rule.onNodeWithText("Link").performTextInput("javascript:alert(1)")
        rule.onNodeWithText("Add").performClick()
        rule.onNodeWithText("That doesn't look like a valid link").assertExists()
        assertNull(added)
    }

    @Test fun addsTheLinkWithAnOptionalTitle() {
        show()
        rule.onNodeWithText("Link").performTextInput("example.com/pan")
        rule.onNodeWithText("Title (optional)").performTextInput(" My pan ")
        rule.onNodeWithText("Add").performClick()
        assertEquals("https://example.com/pan" to "My pan", added)
    }

    @Test fun clipboardIsReadOnlyOnTap_a26() {
        var reads = 0
        show { reads++; "https://example.com/pasted" }
        assertEquals(0, reads)
        rule.onNodeWithText("Paste").performClick()
        assertEquals(1, reads)
        rule.onNodeWithText("https://example.com/pasted").assertExists()
    }

    @Test fun emptyClipboardSaysSo_a26() {
        show { "  " }
        rule.onNodeWithText("Paste").performClick()
        rule.onNodeWithText("Clipboard is empty").assertExists()
    }

    @Test fun noPasteButtonWhenTheClipboardHasNoText() {
        show(clipboardHasText = false)
        rule.onNodeWithText("Paste").assertDoesNotExist()
    }
}
