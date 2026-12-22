package com.stashista.app

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import com.stashista.core.model.SaveSource
import com.stashista.core.model.ShareConfig
import com.stashista.core.model.TextSafety
import com.stashista.core.model.UrlSafety
import com.stashista.core.model.UrlUtils
import com.stashista.core.model.shelf.Detected
import com.stashista.core.model.shelf.SmartInput

/** What an intent from outside means for the app (SECURITY_PLAN section 7). */
sealed interface Incoming {
    /** A link that passed `UrlSafety`, ready for the save pipeline. */
    data class SaveUrl(
        val url: String,
        val title: String?,
        val source: SaveSource,
        /** How many different links the text held. Only the first one, [url], is saved. */
        val links: Int = 1,
    ) : Incoming

    /** One of our own links. The preview page decodes [payload] and says what is wrong with it; nothing is saved. */
    data class PreviewLink(val payload: String) : Incoming

    /** A content:// address that may be a collection file. The preview page reads it; nothing is saved. */
    data class PreviewFile(val source: String) : Incoming

    /** A shared picture or PDF: a content:// address of another app. */
    data class KeepFile(val source: String) : Incoming

    /** A share or open-with that holds no usable link: the user is told, nothing is saved. */
    data object NoLink : Incoming

    /** Not for us: other actions, a relaunch from recents, unreadable extras. */
    data object Ignore : Incoming
}

/**
 * Turns an intent from another app into an [Incoming]. Everything in it is untrusted: only the text, the subject and the
 * data address are read, each cut to a fixed size, and for a file its one stream address; other extras, flags, a component or
 * a nested intent are never used, and no intent that was received is ever started. [IncomingBox] counts how many come in.
 */
object IncomingIntentParser {
    private const val MAX_TEXT = 10_000
    private const val MAX_SUBJECT = 500
    private const val MAX_ADDRESS = 4_000

    /** The letters of a payload. What it holds is for `LinkPayloadCodec`, which can also say "made by a newer version". */
    private val PAYLOAD = Regex("[A-Za-z0-9_-]{1,1500}")

    private val SPACES = Regex("""\s+""")

    fun parse(intent: Intent?): Incoming = try {
        when {
            intent == null -> Incoming.Ignore
            intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0 -> Incoming.Ignore // recents replays the old intent
            intent.action == Intent.ACTION_SEND -> send(intent)
            intent.action == Intent.ACTION_VIEW -> view(intent)
            else -> Incoming.Ignore
        }
    } catch (e: RuntimeException) {
        Incoming.Ignore // BadParcelableException, ClassCastException and the like from a forged extra
    }

    private fun send(intent: Intent): Incoming {
        val type = intent.type?.lowercase()?.substringBefore(';')?.trim().orEmpty()
        when {
            type == "text/plain" -> Unit
            type == "application/octet-stream" || type == "application/x-stashista" -> return stream(intent)?.let(Incoming::PreviewFile) ?: Incoming.Ignore
            type == "application/pdf" || type.startsWith("image/") -> return stream(intent)?.let(Incoming::KeepFile) ?: Incoming.Ignore
            else -> return Incoming.Ignore
        }
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.take(MAX_TEXT)
        // Before the first web address: the title of a shared item can hold one too.
        text?.split(SPACES)?.firstNotNullOfOrNull(ShareConfig::payloadOf)?.let { return preview(it) }
        val subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()?.take(MAX_SUBJECT * 4)
        val found = UrlUtils.extractUrl(text) ?: UrlUtils.extractUrl(subject)
        val url = found?.let { UrlSafety.parse(it)?.url } ?: return Incoming.NoLink
        // A subject that is only the link again is no title.
        val title = TextSafety.clean(subject, MAX_SUBJECT).takeIf { it.isNotEmpty() && UrlUtils.extractUrl(it) == null }
        val links = SmartInput.detect(text.orEmpty()).count { it is Detected.Link }.coerceAtLeast(1)
        return Incoming.SaveUrl(url, title, SaveSource.SHARE, links)
    }

    private fun view(intent: Intent): Incoming {
        val uri = intent.data ?: return Incoming.Ignore
        when (uri.scheme?.lowercase()) {
            "http", "https" -> Unit
            "content" -> return foreign(uri)?.let(Incoming::PreviewFile) ?: Incoming.Ignore
            ShareConfig.APP_SCHEME -> {
                val payload = uri.pathSegments.singleOrNull()
                return if (uri.host == "l" && payload != null && PAYLOAD.matches(payload)) Incoming.PreviewLink(payload) else Incoming.Ignore
            }
            else -> return Incoming.Ignore
        }
        // Our own page is never saved as a link, also when its payload is missing.
        if (uri.host.equals(ShareConfig.SITE_HOST, ignoreCase = true) && uri.path == "/l") return preview(ShareConfig.payloadOf(uri.toString()))
        val url = UrlSafety.parse(uri.toString())?.url ?: return Incoming.NoLink
        return Incoming.SaveUrl(url, null, SaveSource.OPEN_WITH)
    }

    private fun preview(payload: String?): Incoming =
        if (payload != null && PAYLOAD.matches(payload)) Incoming.PreviewLink(payload) else Incoming.NoLink

    /** Exactly one address; a list is not taken. */
    private fun stream(intent: Intent): String? = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(::foreign)

    /**
     * Only content:// of another app: nobody may make us read our own files. Whoever opens it (`ImportInbox`, `FileKeeper`) checks again,
     * by the owner of the address. Parsed from its text, so that what is checked here is what is opened there.
     */
    private fun foreign(given: Uri): String? {
        val text = given.toString().takeIf { it.length <= MAX_ADDRESS } ?: return null
        val uri = Uri.parse(text)
        val owner = uri.authority?.substringAfterLast('@').orEmpty()
        return text.takeIf { uri.scheme == "content" && owner.isNotEmpty() && !owner.startsWith(BuildConfig.APPLICATION_ID) }
    }
}
