package com.stashista.app

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.net.Uri
import com.stashista.core.model.Failure
import com.stashista.core.model.Outcome
import com.stashista.core.model.ShareTarget
import com.stashista.core.model.fake.FakeFileKeeper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** SECURITY_PLAN 7: what leaves the app, and to whom. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class ShareSenderTest {
    private val app = RuntimeEnvironment.getApplication()
    private val files = FakeFileKeeper()
    private val sender = AndroidShareSender(app, files)
    private val ours = "content://${app.packageName}.files/out/x/Trip.stashista"

    private fun install(name: String) = shadowOf(app.packageManager).installPackage(
        PackageInfo().apply { packageName = name; applicationInfo = ApplicationInfo().apply { packageName = name; enabled = true } },
    )

    @Suppress("DEPRECATION")
    private fun chosenFrom(chooser: Intent): Intent {
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val hidden = chooser.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS)!!.map { (it as ComponentName).className }.toSet()
        assertEquals(setOf(ShareCardActivity::class.java.name, MainActivity::class.java.name), hidden)
        return chooser.getParcelableExtra(Intent.EXTRA_INTENT)!!
    }

    private fun next(): Intent = shadowOf(app).nextStartedActivity

    @Suppress("DEPRECATION")
    private fun assertReadOnly(sent: Intent, uri: String, type: String) {
        assertEquals(type, sent.type)
        assertEquals(Uri.parse(uri), sent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertEquals(Uri.parse(uri), sent.clipData!!.getItemAt(0).uri)
        assertTrue(sent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(0, sent.flags and (Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION))
    }

    @Test fun withoutWhatsAppEverythingGoesThroughTheListOfApps() {
        assertFalse(sender.hasWhatsApp)
        assertEquals(Outcome.Ok(Unit), sender.sendText("A\nhttps://example.org/", "A", ShareTarget.WHATSAPP))
        val sent = chosenFrom(next())
        assertEquals("text/plain", sent.type)
        assertEquals("A\nhttps://example.org/", sent.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("A", sent.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    @Test fun whatsAppGetsItDirectlyAndTheBusinessAppIsTheSecondChoice() {
        install("com.whatsapp.w4b")
        assertTrue(sender.hasWhatsApp)
        sender.sendFile(ours, ShareTarget.WHATSAPP)
        assertEquals("com.whatsapp.w4b", next().also { assertReadOnly(it, ours, "application/octet-stream") }.`package`)
        install("com.whatsapp")
        sender.sendText("x", null, ShareTarget.WHATSAPP)
        assertEquals("com.whatsapp", next().`package`)
        sender.sendFile(ours, ShareTarget.ANY_APP)
        assertReadOnly(chosenFrom(next()), ours, "application/octet-stream")
    }

    @Test fun onlyFilesMadeForSendingAndKeptFilesLeave() {
        listOf("file:///data/data/x/databases/stashista.db", "content://${app.packageName}.kept/saved/x/a.pdf", "content://com.other/x").forEach {
            assertEquals(it, Outcome.Failed(Failure.UNSUPPORTED), sender.sendFile(it, ShareTarget.ANY_APP))
        }
        assertNull(shadowOf(app).nextStartedActivity)
        runBlocking { sender.sendKept("abc") }
        assertReadOnly(chosenFrom(next()), "content://fake.kept/abc/file.pdf", "application/pdf")
        files.deleted += "gone"
        assertEquals(Outcome.Failed(Failure.NOT_FOUND), runBlocking { sender.sendKept("gone") })
    }
}
