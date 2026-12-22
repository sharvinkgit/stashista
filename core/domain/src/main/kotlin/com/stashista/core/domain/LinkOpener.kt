package com.stashista.core.domain

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.UrlUtils
import com.stashista.core.model.LinkOpener
import com.stashista.core.model.OpenWith
import com.stashista.core.model.Outcome
import com.stashista.core.model.UrlSafety

/** A kept file as another app may read it: a `content://` address, its type and its name. */
data class OpenableFile(val uri: String, val mime: String, val name: String)

/** The part of opening a link that needs Android. Fake in tests. */
interface LinkLauncher {
    /** Opens [url] in the app [packageName]. False when that app is not installed or refuses. */
    fun viewInApp(url: String, packageName: String): Boolean

    /** Opens [url] in another app, normally the default browser, never in Stashista itself. False when none can. */
    fun viewExternal(url: String): Boolean

    /** Shows the system share sheet. False when no app can share. */
    fun share(text: String, subject: String?): Boolean

    /** A number in the dialler (no call is made), a new email, a place, or a file with its [mime] type. */
    fun openOther(kind: LinkKind, uri: String, mime: String? = null): Boolean
}

/**
 * Opens and shares saved links (PARITY E15, E16, E17). A link is untrusted: it must pass [UrlSafety] (http and https
 * only, no user name, no look-alike tricks) before any app sees it; anything else is refused with
 * [Failure.INVALID_LINK], never opened as raw text (SECURITY_PLAN 2.1). [Failure.NOT_FOUND] means no app could take it.
 *
 * - Every social link opens its own app when [openLinksInApps] is on and the app is installed ([APP_PACKAGES]).
 *   Fallback is the web: Instagram in the external browser (as in v1.2), other sites in the in-app browser.
 * - All other links open in the in-app browser ([openInAppBrowser] is the browser screen; it is given only safe links).
 * - [OpenWith.EXTERNAL_BROWSER] always uses another app.
 */
class DefaultLinkOpener(
    private val launcher: LinkLauncher,
    private val openInAppBrowser: (String) -> Boolean,
    private val openLinksInApps: () -> Boolean,
    /** Looks up a kept file by its ID; null = gone. */
    private val keptFile: (id: String) -> OpenableFile? = { null },
) : LinkOpener {

    companion object {
        private val TEL = Regex("""tel:\+?\d{3,20}""")
        private val MAILTO = Regex("""mailto:[^?&#\s,;]+@[^?&#\s,;]+""") // no extra recipients or headers
        /** Package of each social app (canonical names of `FolderNormalizer.SOCIAL_APPS`). */
        val APP_PACKAGES: Map<String, String> = mapOf(
            "Instagram" to "com.instagram.android",
            "YouTube" to "com.google.android.youtube",
            "Facebook" to "com.facebook.katana",
            "X" to "com.twitter.android",
            "WhatsApp" to "com.whatsapp",
            "Telegram" to "org.telegram.messenger",
            "TikTok" to "com.zhiliaoapp.musically",
            "Pinterest" to "com.pinterest",
            "LinkedIn" to "com.linkedin.android",
            "Reddit" to "com.reddit.frontpage",
            "Snapchat" to "com.snapchat.android",
            "Threads" to "com.instagram.barcelona",
            "Discord" to "com.discord",
        )
    }

    /** A written address is checked as it is; only a bare "example.com/a" (no scheme) gets "https://" first. */
    private fun safe(text: String): String? {
        val raw = text.trim()
        return UrlSafety.parse(if ("://" in raw) raw else UrlUtils.normalizeUrl(raw) ?: raw)?.url
    }

    override fun open(url: String, with: OpenWith): Outcome<Unit> {
        val target = safe(url) ?: return Outcome.Failed(Failure.INVALID_LINK)
        if (with == OpenWith.EXTERNAL_BROWSER) return done(launcher.viewExternal(target))
        val app = UrlUtils.socialAppFor(target)
        val pkg = app?.let { APP_PACKAGES[it] }
        if (pkg != null && openLinksInApps() && launcher.viewInApp(target, pkg)) return Outcome.Ok(Unit)
        if (app == "Instagram") return done(launcher.viewExternal(target))
        return done(openInAppBrowser(target) || launcher.viewExternal(target))
    }

    override fun sharePlain(url: String, title: String?): Outcome<Unit> {
        val target = safe(url) ?: return Outcome.Failed(Failure.INVALID_LINK)
        val clean = title?.trim()?.takeIf { it.isNotEmpty() }
        return done(launcher.share(if (clean != null) "$clean\n$target" else target, clean))
    }

    /** The stored address is checked again: it may come from a backup or an older version. */
    override fun openItem(link: LinkItem): Outcome<Unit> {
        val url = link.url
        val web = url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
        return when (link.kind) {
            LinkKind.LINK -> open(url)
            LinkKind.MAP -> when {
                web -> open(url, OpenWith.EXTERNAL_BROWSER) // the maps app takes its own links
                url.startsWith("geo:0,0?q=") -> done(launcher.openOther(link.kind, url))
                else -> Outcome.Failed(Failure.INVALID_LINK)
            }
            LinkKind.PHONE -> other(link.kind, url, TEL)
            LinkKind.EMAIL -> other(link.kind, url, MAILTO)
            LinkKind.FILE -> {
                val file = url.takeIf { it.startsWith("kept:") }?.let { keptFile(it.removePrefix("kept:")) }
                    ?: return Outcome.Failed(Failure.NOT_FOUND)
                done(launcher.openOther(link.kind, file.uri, file.mime))
            }
        }
    }

    private fun other(kind: LinkKind, url: String, shape: Regex): Outcome<Unit> =
        if (shape.matches(url)) done(launcher.openOther(kind, url)) else Outcome.Failed(Failure.INVALID_LINK)

    private fun done(ok: Boolean): Outcome<Unit> = if (ok) Outcome.Ok(Unit) else Outcome.Failed(Failure.NOT_FOUND)
}

/** [LinkLauncher] over a Context. Not unit tested (needs a device); the rules above are. */
class AndroidLinkLauncher(private val context: Context) : LinkLauncher {

    override fun viewInApp(url: String, packageName: String): Boolean = start(
        Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    override fun viewExternal(url: String): Boolean {
        val intent = externalViewIntent(Uri.parse(url)) ?: return false
        return start(intent)
    }

    override fun share(text: String, subject: String?): Boolean {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (subject != null) putExtra(Intent.EXTRA_SUBJECT, subject)
        }
        val chooser = Intent.createChooser(send, "Share link")
        if (context.findActivity() == null) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return start(chooser)
    }

    override fun openOther(kind: LinkKind, uri: String, mime: String?): Boolean {
        val target = Uri.parse(uri)
        val intent = when (kind) {
            LinkKind.PHONE -> Intent(Intent.ACTION_DIAL, target)
            LinkKind.EMAIL -> Intent(Intent.ACTION_SENDTO, target)
            LinkKind.FILE -> Intent(Intent.ACTION_VIEW).setDataAndType(target, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            else -> Intent(Intent.ACTION_VIEW, target)
        }
        return start(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun start(intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    /**
     * ACTION_VIEW that does not resolve back to Stashista (which handles http and https links to save them). Null when
     * no other app can open the link. The app manifest must declare `<queries>` for https VIEW, or the handler list
     * is empty and the system decides.
     */
    @Suppress("DEPRECATION")
    private fun externalViewIntent(uri: Uri): Intent? {
        val base = Intent(Intent.ACTION_VIEW, uri)
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pm = context.packageManager
        val own = context.packageName
        return try {
            val handlers = pm.queryIntentActivities(base, 0).mapNotNull { it.activityInfo?.packageName }.distinct()
            val others = handlers.filter { it != own }
            if (handlers.isEmpty()) return base
            if (others.isEmpty()) return null
            if (own !in handlers) return base
            val default = pm.resolveActivity(base, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            when {
                default != null && default in others -> base.setPackage(default)
                others.size == 1 -> base.setPackage(others.first())
                else -> {
                    val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com/"))
                        .addCategory(Intent.CATEGORY_BROWSABLE)
                    val browser = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
                    base.setPackage(if (browser != null && browser in others) browser else others.first())
                }
            }
        } catch (e: RuntimeException) {
            base
        }
    }

    private fun Context.findActivity(): Activity? {
        var current: Context? = this
        while (current != null) {
            if (current is Activity) return current
            current = (current as? ContextWrapper)?.baseContext
        }
        return null
    }
}
