package com.stashista.app

import android.content.Intent
import com.stashista.core.model.SaveSource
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

    /** A share or open-with that holds no usable link: the user is told, nothing is saved. */
    data object NoLink : Incoming

    /** Not for us: other actions, a relaunch from recents, unreadable extras. */
    data object Ignore : Incoming
}

/**
 * Turns an intent from another app into an [Incoming]. Everything in it is untrusted: only the text, the subject and the
 * data address are read, each cut to a fixed size; other extras, flags, a component or a nested intent are never used, and
 * no intent that was received is ever started. Share files and Stashista's own links come with the sharing module.
 *
 * shortcut: the flood limit (more than 20 outside links in 10 seconds) is not built; every link is still queued, none
 * is dropped. Add the "pause and ask once" message with the sharing work.
 */
object IncomingIntentParser {
    private const val MAX_TEXT = 10_000
    private const val MAX_SUBJECT = 500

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
        if (intent.type?.lowercase()?.startsWith("text/plain") != true) return Incoming.Ignore
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.take(MAX_TEXT)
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
        if (uri.scheme?.lowercase() !in setOf("http", "https")) return Incoming.Ignore
        val url = UrlSafety.parse(uri.toString())?.url ?: return Incoming.NoLink
        return Incoming.SaveUrl(url, null, SaveSource.OPEN_WITH)
    }
}
