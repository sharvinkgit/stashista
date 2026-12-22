package com.stashista.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.stashista.core.model.Failure
import com.stashista.core.model.FileKeeper
import com.stashista.core.model.Outcome
import com.stashista.core.model.ShareSender
import com.stashista.core.model.ShareTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sends with WhatsApp directly, or through Android's own list of apps (SECURITY_PLAN 7). A file goes out as an address of one of our
 * two providers with a read grant, which Android gives only to the app the person chooses. Every intent is made here.
 */
class AndroidShareSender(private val context: Context, private val files: FileKeeper) : ShareSender {
    override val hasWhatsApp get() = whatsApp() != null

    override fun sendText(text: String, subject: String?, target: ShareTarget): Outcome<Unit> {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        if (subject != null) send.putExtra(Intent.EXTRA_SUBJECT, subject)
        return start(send, target)
    }

    override fun sendFile(contentUri: String, target: ShareTarget): Outcome<Unit> {
        val uri = Uri.parse(contentUri)
        if (uri.scheme != "content" || uri.authority != shareAuthority(context)) return Outcome.Failed(Failure.UNSUPPORTED)
        return start(file(uri, "application/octet-stream"), target)
    }

    override suspend fun sendKept(id: String): Outcome<Unit> = withContext(Dispatchers.IO) {
        val kept = files.find(id) ?: return@withContext Outcome.Failed(Failure.NOT_FOUND)
        start(file(Uri.parse(kept.uri), kept.mime), ShareTarget.ANY_APP)
    }

    private fun file(uri: Uri, type: String) = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .apply { clipData = ClipData.newRawUri(null, uri) } // the grant follows the clip

    private fun start(send: Intent, target: ShareTarget): Outcome<Unit> {
        val app = if (target == ShareTarget.WHATSAPP) whatsApp() else null
        val intent = if (app != null) {
            send.setPackage(app)
        } else {
            Intent.createChooser(send, null).putExtra(
                Intent.EXTRA_EXCLUDE_COMPONENTS, // not back to ourselves
                arrayOf(ComponentName(context, ShareCardActivity::class.java), ComponentName(context, MainActivity::class.java)),
            )
        }
        return try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Outcome.Ok(Unit)
        } catch (e: ActivityNotFoundException) {
            Outcome.Failed(Failure.NOT_FOUND)
        } catch (e: SecurityException) {
            Outcome.Failed(Failure.NOT_FOUND)
        }
    }

    /** WhatsApp, else WhatsApp Business. Both are named under `<queries>`. */
    private fun whatsApp(): String? = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull {
        try {
            context.packageManager.getApplicationInfo(it, 0).enabled
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }
}

/** The provider for `cache/share_out`. */
internal fun shareAuthority(context: Context) = "${context.packageName}.files"
