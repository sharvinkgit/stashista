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
        listOf("file:///data/data/com.stashista.app/databases/v1.db", "intent://x#Intent;scheme=https;end", "javascript:alert(1)")
            .forEach { assertEquals(it, Incoming.Ignore, IncomingIntentParser.parse(view(it))) }
        assertEquals(Incoming.NoLink, IncomingIntentParser.parse(view("https://user:pw@example.org/")))
    }

    private val payload = "1eJyrVkrLz1eyUkpKLFKqBQAhZQQnz"

    @Test fun ourOwnLinksOpenAPreviewAndAreNeverSaved() {
        val preview = Incoming.PreviewLink(payload)
        val own = "https://sharvinkgit.github.io/l#$payload"
        assertEquals(preview, IncomingIntentParser.parse(view(own)))
        assertEquals(preview, IncomingIntentParser.parse(view("https://SHARVINKGIT.github.io/l#$payload")))
        assertEquals(preview, IncomingIntentParser.parse(view("stashista://l/$payload")))
        assertEquals("a web address in the title does not win", preview, IncomingIntentParser.parse(send("Look https://example.org/a\n$own")))
        listOf("https://sharvinkgit.github.io/l", "https://sharvinkgit.github.io/l?x=1#$payload", "$own;S.x=1", "https://sharvinkgit.github.io/l#" + "a".repeat(1_501))
            .forEach { assertEquals(it, Incoming.NoLink, IncomingIntentParser.parse(view(it))) }
        listOf("stashista://l/a/b", "stashista://other/$payload", "stashista://l/a%2Fb", "stashista://l").forEach {
            assertEquals(it, Incoming.Ignore, IncomingIntentParser.parse(view(it)))
        }
        listOf("https://sharvinkgit.github.io/login", "https://sharvinkgit.github.io.evil.example/l#$payload").forEach {
            assertEquals(it, Incoming.SaveUrl(it, null, SaveSource.OPEN_WITH), IncomingIntentParser.parse(view(it)))
        }
    }

    private fun sendFile(type: String, stream: Any?) = Intent(Intent.ACTION_SEND).setType(type).apply {
        when (stream) {
            is Uri -> putExtra(Intent.EXTRA_STREAM, stream)
            is ArrayList<*> -> @Suppress("UNCHECKED_CAST") putParcelableArrayListExtra(Intent.EXTRA_STREAM, stream as ArrayList<Uri>)
            is String -> putExtra(Intent.EXTRA_STREAM, stream)
        }
    }

    @Test fun oneFileOfAnotherAppIsTakenAndOnlyByItsAddress() {
        val file = Uri.parse("content://com.chat.files/doc/7")
        assertEquals(Incoming.PreviewFile("$file"), IncomingIntentParser.parse(Intent(Intent.ACTION_VIEW).setDataAndType(file, "application/octet-stream")))
        assertEquals(Incoming.PreviewFile("$file"), IncomingIntentParser.parse(sendFile("application/octet-stream", file)))
        assertEquals(Incoming.PreviewFile("$file"), IncomingIntentParser.parse(sendFile("application/x-stashista", file)))
        assertEquals(Incoming.KeepFile("$file"), IncomingIntentParser.parse(sendFile("image/png", file)))
        assertEquals(Incoming.KeepFile("$file"), IncomingIntentParser.parse(sendFile("application/pdf", file)))
        val own = BuildConfig.APPLICATION_ID
        val bad = listOf(
            Uri.parse("content://$own.kept/saved/x"), Uri.parse("content://0@$own.files/out/x"), Uri.parse("content://$own/x"), Uri.parse("content:///x"),
            Uri.parse("file:///data/data/$own/databases/stashista.db"), Uri.parse("https://example.org/a.pdf"), arrayListOf(file, file), "$file", null,
        )
        for (type in listOf("application/octet-stream", "application/pdf")) {
            bad.forEach { assertEquals("$type $it", Incoming.Ignore, IncomingIntentParser.parse(sendFile(type, it))) }
        }
        assertEquals(Incoming.Ignore, IncomingIntentParser.parse(sendFile("application/zip", file)))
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
