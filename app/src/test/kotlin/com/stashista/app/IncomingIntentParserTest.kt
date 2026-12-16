package com.stashista.app

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.stashista.core.model.SaveSource
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** SECURITY_PLAN section 7: what a forged or odd intent may and may not do. */
@RunWith(RobolectricTestRunner::class)
class IncomingIntentParserTest {
    private fun send(text: String?, subject: String? = null, type: String = "text/plain") =
        Intent(Intent.ACTION_SEND).setType(type).apply {
            text?.let { putExtra(Intent.EXTRA_TEXT, it) }
            subject?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
        }

    private fun view(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url))

    @Test fun aSharedLinkInsideTextIsFoundAndKeepsASubjectAsTitle() {
        val r = IncomingIntentParser.parse(send("Look at this https://example.org/a?x=1 great", subject = "Nice page"))
        assertEquals(Incoming.SaveUrl("https://example.org/a?x=1", "Nice page", SaveSource.SHARE), r)
    }

    @Test fun aLinkOnlyInTheSubjectIsFound_a04() {
        val r = IncomingIntentParser.parse(send("no link here", subject = "https://example.org/s"))
        assertEquals(Incoming.SaveUrl("https://example.org/s", null, SaveSource.SHARE), r)
    }

    @Test fun aSubjectThatIsOnlyTheLinkIsNoTitle() {
        val r = IncomingIntentParser.parse(send("https://example.org/a", subject = "https://example.org/a")) as Incoming.SaveUrl
        assertEquals(null, r.title)
    }

    @Test fun textWithoutALinkAndUnsafeLinksAreNoLink() {
        assertEquals(Incoming.NoLink, IncomingIntentParser.parse(send("hello there")))
        assertEquals(Incoming.NoLink, IncomingIntentParser.parse(send(null)))
        assertEquals(Incoming.NoLink, IncomingIntentParser.parse(send("https://user:pw@example.org/")))
        assertEquals(Incoming.NoLink, IncomingIntentParser.parse(send("javascript:alert(1) intent://x#Intent;end")))
    }

    @Test fun openWithTakesOnlyWebAddresses() {
        assertEquals(Incoming.SaveUrl("https://example.org/p", null, SaveSource.OPEN_WITH), IncomingIntentParser.parse(view("https://example.org/p")))
        listOf("file:///data/data/com.stashista.app/databases/v1.db", "content://other/x", "intent://x#Intent;scheme=https;end", "javascript:alert(1)")
            .forEach { assertEquals(it, Incoming.Ignore, IncomingIntentParser.parse(view(it))) }
        assertEquals(Incoming.NoLink, IncomingIntentParser.parse(view("https://user:pw@example.org/")))
    }

    @Test fun otherActionsAndFileTypesAreIgnored() {
        assertEquals(Incoming.Ignore, IncomingIntentParser.parse(null))
        assertEquals(Incoming.Ignore, IncomingIntentParser.parse(Intent(Intent.ACTION_MAIN)))
        assertEquals(Incoming.Ignore, IncomingIntentParser.parse(Intent(Intent.ACTION_DELETE, Uri.parse("https://example.org/"))))
        assertEquals(Incoming.Ignore, IncomingIntentParser.parse(send("https://example.org/", type = "application/octet-stream")))
    }

    @Test fun aLaunchFromRecentsIsIgnored() {
        val i = send("https://example.org/a").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertEquals(Incoming.Ignore, IncomingIntentParser.parse(i))
    }

    @Test fun unknownExtrasAndANestedIntentAreNeverUsed() {
        val i = send("https://example.org/a").apply {
            putExtra(Intent.EXTRA_INTENT, Intent().setComponent(ComponentName("com.evil", "com.evil.X")))
            putExtra(Intent.EXTRA_STREAM, Uri.parse("file:///data/data/com.stashista.app/databases/v1.db"))
            putExtra("android.intent.extra.REPLACEMENT_EXTRAS", Bundle())
        }
        assertEquals(Incoming.SaveUrl("https://example.org/a", null, SaveSource.SHARE), IncomingIntentParser.parse(i))
    }

    @Test fun aWrongTypedExtraDoesNotCrash() {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, 42).putExtra(Intent.EXTRA_SUBJECT, Bundle())
        assertEquals(Incoming.NoLink, IncomingIntentParser.parse(i))
    }

    @Test fun aHugeTextIsCutBeforeItIsSearched() {
        val far = "x ".repeat(6_000) + "https://example.org/late"
        assertEquals(Incoming.NoLink, IncomingIntentParser.parse(send(far)))
    }

    @Test fun anIntentWhoseExtrasCannotBeReadIsIgnored() {
        val i = object : Intent(ACTION_SEND) {
            override fun getCharSequenceExtra(name: String?): CharSequence? = throw android.os.BadParcelableException("forged")
        }.setType("text/plain")
        assertEquals(Incoming.Ignore, IncomingIntentParser.parse(i))
    }
}
