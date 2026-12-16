package com.stashista.feature.browser

import com.stashista.core.model.PersonalField
import com.stashista.core.model.TextSafety
import com.stashista.core.model.UrlSafety
import java.net.URI
import java.net.URISyntaxException

/** The page Fill works on. The real one wraps the WebView; tests use a hostile fake. */
internal interface FillPage {
    /** The top page's address as the WebView reports it, not as the page says. */
    val url: String?

    /** Goes up on every navigation and every history change, so a page that moved on is noticed. */
    val generation: Long

    /** Runs [script] in the top frame and returns its JSON answer, or null. */
    suspend fun run(script: String): String?
}

/** One row of the preview. [pageLabel] is what the page calls the field (cleaned); [detailLabel] is the user's own name for the value. */
internal data class FillItem(
    val index: Int,
    val signature: String,
    val pageLabel: String,
    val detailLabel: String,
    val value: String,
    val ticked: Boolean = true,
)

/** "Fill on [host]?" with every field and value (SECURITY_PLAN 8 step 4). [origin] and [href] are what the second script checks. */
internal data class FillPreview(
    val host: String,
    val origin: String,
    val href: String,
    val pageUrl: String,
    val generation: Long,
    val items: List<FillItem>,
)

internal enum class FillStop { NO_PAGE, HTTPS_ONLY, NO_DETAILS, NO_FIELDS, TOO_LARGE, PAGE_CHANGED }

internal sealed interface FillStep {
    data class Ready(val preview: FillPreview) : FillStep
    data class Filled(val count: Int) : FillStep
    data class Stopped(val why: FillStop) : FillStep
}

/**
 * The two-step Fill (PARITY K11, K12; SECURITY_PLAN 8). Called only after the user taps Fill ([prepare]) and then taps
 * Fill again in the preview ([fill]).
 */
internal object Filler {
    private const val PAGE_LABEL_MAX = 60

    suspend fun prepare(page: FillPage, details: List<PersonalField>): FillStep {
        val pageUrl = page.url ?: return FillStep.Stopped(FillStop.NO_PAGE)
        val safe = UrlSafety.withoutUserInfo(pageUrl) ?: return FillStep.Stopped(FillStop.NO_PAGE)
        if (!safe.url.startsWith("https://")) return FillStep.Stopped(FillStop.HTTPS_ONLY)
        val origin = originOf(safe.url, safe.host) ?: return FillStep.Stopped(FillStop.NO_PAGE)
        if (details.none { it.value.isNotBlank() }) return FillStep.Stopped(FillStop.NO_DETAILS)
        val generation = page.generation

        val answer = page.run(FillScripts.SCAN)
        if (page.generation != generation || page.url != pageUrl) return FillStep.Stopped(FillStop.PAGE_CHANGED)
        val scan = when (val read = FieldScanReader.read(answer)) {
            ScanRead.TooLarge -> return FillStep.Stopped(FillStop.TOO_LARGE)
            ScanRead.Broken -> return FillStep.Stopped(FillStop.NO_FIELDS)
            is ScanRead.Ok -> read.scan
        }
        // The answer must come from the page we show: same origin as the WebView's own address.
        if (scan.origin != origin) return FillStep.Stopped(FillStop.PAGE_CHANGED)
        val matches = FieldMatcher.match(scan.fields.filter { FieldRules.fillable(it, scan) }, details)
        if (matches.isEmpty()) return FillStep.Stopped(FillStop.NO_FIELDS)
        val items = matches.map { m ->
            FillItem(m.field.index, m.field.signature, pageLabelOf(m.field), m.detail.label, m.value)
        }
        return FillStep.Ready(FillPreview(safe.displayHost, origin, scan.href, pageUrl, generation, items))
    }

    suspend fun fill(page: FillPage, preview: FillPreview): FillStep {
        val ticked = preview.items.filter { it.ticked }
        if (ticked.isEmpty()) return FillStep.Filled(0)
        if (page.generation != preview.generation || page.url != preview.pageUrl) return FillStep.Stopped(FillStop.PAGE_CHANGED)
        val answer = page.run(FillScripts.fill(preview.origin, preview.href, ticked))
        val count = answer?.trim()?.toIntOrNull() ?: return FillStep.Filled(0)
        if (count < 0) return FillStep.Stopped(FillStop.PAGE_CHANGED)
        return FillStep.Filled(count.coerceAtMost(ticked.size))
    }

    /** `https://host[:port]` as `location.origin` writes it. Null when the address cannot be read. */
    fun originOf(url: String, host: String): String? = try {
        val port = URI(url).port
        val shownHost = if (host.contains(':')) "[$host]" else host
        "https://$shownHost" + if (port == -1 || port == 443) "" else ":$port"
    } catch (e: URISyntaxException) {
        null
    }

    private fun pageLabelOf(f: PageField): String {
        val text = listOf(f.label, f.placeholder, f.ariaLabel, f.title, f.name, f.id).firstOrNull { it.isNotBlank() } ?: f.type
        return TextSafety.clean(text, PAGE_LABEL_MAX)
    }
}
