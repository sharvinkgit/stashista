package com.stashista.feature.browser

import android.content.Intent
import android.net.Uri
import com.stashista.core.model.UrlSafety
import java.net.URISyntaxException
import java.util.Locale

/**
 * Another app a page asked to open: only what we keep from the page's link. [data] is null when an `intent:` link named
 * an app but no address; then only [fallbackUrl] and the store page are tried.
 */
internal data class ExternalTarget(val data: String?, val packageName: String?, val fallbackUrl: String?)

/** What a page's non-web link becomes. */
internal sealed interface ExternalLink {
    /** Ask "Open in another app?", then start [target] rebuilt by [ExternalLinks.intentFor]. */
    data class App(val target: ExternalTarget) : ExternalLink

    /** An `intent:` link that is really a web address for no particular app: load it here instead. */
    data class Web(val url: String) : ExternalLink
}

internal sealed interface ExternalResult {
    data object Opened : ExternalResult
    data class LoadFallback(val url: String) : ExternalResult
    data object NotFound : ExternalResult
}

/**
 * Links from a page that leave the browser (PARITY K08, SECURITY_PLAN 8). The page's intent is never started. A new
 * `ACTION_VIEW` is built from the address and the app name only: no extras, flags, selector, component, type or clip
 * data, so a page cannot reach a private part of another app or hand out file grants. `CATEGORY_BROWSABLE` is added, so
 * only screens that agreed to be opened from a browser can answer. Stashista itself is never a target, a fallback must
 * pass [UrlSafety], and the store address is built here from a checked app name.
 */
internal object ExternalLinks {
    const val MAX_LENGTH = UrlSafety.MAX_LENGTH

    /** Schemes that never leave the browser: local files, our own links, code, nested intents. */
    val BLOCKED = setOf(
        "javascript", "vbscript", "file", "content", "data", "blob", "about", "stashista", "intent", "android-app",
        "filesystem", "jar", "view-source", "chrome", "chrome-extension", "ws", "wss", "ftp",
    )
    private val SCHEME = Regex("""^[a-z][a-z0-9+.\-]{0,31}$""")
    private val PACKAGE = Regex("""^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$""")

    fun schemeOf(url: String): String? =
        url.substringBefore(':', "").lowercase(Locale.ROOT).takeIf { SCHEME.matches(it) }

    /** Null = refused: nothing opens and nothing loads. */
    fun parse(raw: String, ownPackage: String): ExternalLink? {
        if (raw.length > MAX_LENGTH || raw.any { it.isISOControl() || it.isWhitespace() || it == '\\' }) return null
        val scheme = schemeOf(raw) ?: return null
        if (scheme == "http" || scheme == "https" || scheme in BLOCKED && scheme != "intent") return null
        if (scheme == "intent") return parseIntent(raw, ownPackage)
        return ExternalLink.App(ExternalTarget(raw, null, null))
    }

    private fun parseIntent(raw: String, ownPackage: String): ExternalLink? {
        val parsed = try {
            Intent.parseUri(raw, Intent.URI_INTENT_SCHEME)
        } catch (e: URISyntaxException) {
            return null
        } catch (e: RuntimeException) { // a broken extra, number or flag in the link
            return null
        }
        val pkg = parsed.`package`
        if (pkg != null && (!PACKAGE.matches(pkg) || pkg.length > 255 || pkg == ownPackage)) return null
        val fallback = try {
            parsed.getStringExtra("browser_fallback_url")?.let { UrlSafety.parse(it)?.url }
        } catch (e: RuntimeException) {
            null
        }
        val data = parsed.data?.toString()
        if (data == null) return if (pkg != null) ExternalLink.App(ExternalTarget(null, pkg, fallback)) else null
        val dataScheme = schemeOf(data) ?: return null
        if (dataScheme in BLOCKED) return null
        if (dataScheme == "http" || dataScheme == "https") {
            val safe = UrlSafety.parse(data)?.url ?: return null
            return if (pkg == null) ExternalLink.Web(safe) else ExternalLink.App(ExternalTarget(safe, pkg, fallback))
        }
        return ExternalLink.App(ExternalTarget(data, pkg, fallback))
    }

    /** The only intent a page's link can become. */
    fun intentFor(target: ExternalTarget): Intent? {
        val data = target.data ?: return null
        return Intent(Intent.ACTION_VIEW, Uri.parse(data)).addCategory(Intent.CATEGORY_BROWSABLE).apply {
            target.packageName?.let { setPackage(it) }
        }
    }

    /** The store page of a checked app name, built here, never taken from the page. */
    fun storeIntentFor(packageName: String): Intent? {
        if (!PACKAGE.matches(packageName)) return null
        return Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")).addCategory(Intent.CATEGORY_BROWSABLE)
    }

    /** v1.2 order: the app, then the page's web fallback, then the store page, then "No app found". */
    fun open(target: ExternalTarget, start: (Intent) -> Boolean): ExternalResult {
        intentFor(target)?.let { if (start(it)) return ExternalResult.Opened }
        target.fallbackUrl?.let { return ExternalResult.LoadFallback(it) }
        target.packageName?.let(::storeIntentFor)?.let { if (start(it)) return ExternalResult.Opened }
        return ExternalResult.NotFound
    }
}

/** What the browser does with a navigation the page started (SECURITY_PLAN 8). */
internal sealed interface Navigation {
    data object Load : Navigation
    data object Block : Navigation
    data class LoadInstead(val url: String) : Navigation
    data class Ask(val target: ExternalTarget) : Navigation
}

internal object NavigationPolicy {
    /**
     * Only `http` and `https` load (and `about:blank`, `blob:` and `data:` inside frames). `file`, `content`,
     * `javascript`, `stashista` and a top-level `data:` are blocked. Another app is offered only after a tap
     * ([hasGesture]); a page that tries without one is blocked.
     */
    fun decide(url: String, isMainFrame: Boolean, hasGesture: Boolean, ownPackage: String): Navigation {
        val scheme = ExternalLinks.schemeOf(url) ?: return Navigation.Block
        return when {
            scheme == "http" || scheme == "https" -> Navigation.Load
            url.equals("about:blank", ignoreCase = true) -> Navigation.Load
            scheme == "blob" -> Navigation.Load
            scheme == "data" -> if (isMainFrame) Navigation.Block else Navigation.Load
            scheme in ExternalLinks.BLOCKED && scheme != "intent" -> Navigation.Block
            !hasGesture -> Navigation.Block
            else -> when (val link = ExternalLinks.parse(url, ownPackage)) {
                null -> Navigation.Block
                is ExternalLink.Web -> Navigation.LoadInstead(link.url)
                is ExternalLink.App -> Navigation.Ask(link.target)
            }
        }
    }
}
