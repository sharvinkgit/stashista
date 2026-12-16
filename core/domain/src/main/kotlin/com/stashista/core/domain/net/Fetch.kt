package com.stashista.core.domain.net

import com.stashista.core.model.Failure
import okhttp3.MediaType
import java.io.IOException

/**
 * What is fetched, with its caps from SECURITY_PLAN 9.3. Sizes count bytes **after** gzip is unpacked.
 * [allowsCleartext]: a plain `http` link is tried over `https` first; only pages and pictures may then fall back to
 * `http` (old shops need it). Shop JSON is `https` only.
 */
enum class FetchKind(val maxBytes: Long, val totalTimeoutMillis: Long, val allowsCleartext: Boolean, internal val accept: String) {
    PAGE(2L * 1024 * 1024, 20_000, allowsCleartext = true, accept = "text/html,application/xhtml+xml,application/xml;q=0.9"),
    JSON(2L * 1024 * 1024, 10_000, allowsCleartext = false, accept = "application/json,text/javascript;q=0.5"),
    IMAGE(10L * 1024 * 1024, 20_000, allowsCleartext = true, accept = "image/avif,image/webp,image/png,image/jpeg,image/gif;q=0.8"),
    ;

    /** Only HTML, XML, JSON and pictures are read; never SVG (SECURITY_PLAN 9.3). */
    internal fun accepts(type: MediaType?): Boolean {
        if (type == null) return this == PAGE // v1.2 read a page without a type as HTML; JSON and pictures need one
        val main = type.type.lowercase()
        val sub = type.subtype.lowercase()
        return when (this) {
            PAGE -> (main == "text" && sub == "html") || sub == "xhtml+xml" || (sub == "xml" && (main == "text" || main == "application"))
            // Shopify's /products/<name>.js answers JSON as JavaScript. It is parsed as JSON, never run.
            JSON -> (main == "application" && (sub == "json" || sub.endsWith("+json") || sub == "javascript" || sub == "x-javascript")) ||
                (main == "text" && (sub == "json" || sub == "javascript"))
            IMAGE -> main == "image" && sub in IMAGE_TYPES
        }
    }

    private companion object {
        val IMAGE_TYPES = setOf(
            "jpeg", "jpg", "pjpeg", "png", "webp", "gif", "avif", "heic", "heif", "bmp", "x-icon", "vnd.microsoft.icon",
        )
    }
}

/** Why a fetch did not give a body. [failure] is what screens show; the detail is for the caller's own decisions. */
enum class FetchProblem(val failure: Failure) {
    INVALID_URL(Failure.INVALID_LINK),
    LOCAL_ADDRESS(Failure.INVALID_LINK), // the link may be saved and opened, it only gets no preview (SECURITY_PLAN 9.1)
    BAD_PORT(Failure.INVALID_LINK),
    CLEARTEXT(Failure.SITE_BLOCKED),
    INSECURE_REDIRECT(Failure.SITE_BLOCKED),
    TOO_MANY_REDIRECTS(Failure.SITE_BLOCKED),
    WRONG_TYPE(Failure.SITE_BLOCKED),
    TOO_BIG(Failure.SITE_BLOCKED),
    HTTP_STATUS(Failure.SITE_BLOCKED),
    TLS(Failure.SITE_BLOCKED),
    TIMEOUT(Failure.TIMEOUT),
    OFFLINE(Failure.OFFLINE),
}

/** Response headers callers may read. Anything else is dropped. */
internal val KEPT_HEADERS = setOf("x-shopid", "x-shopify-stage")

sealed interface FetchResult {
    /**
     * [finalUrl] is the address after redirects. [status] may be an error for pages: a 403 bot wall is still read
     * so the scraper can recognise it. [truncated]: a page longer than its cap; [body] holds its first bytes.
     */
    class Ok(
        val finalUrl: String, val status: Int, val contentType: String?, val body: ByteArray, val truncated: Boolean,
        /** Only the names in [KEPT_HEADERS], lower case, each value cut to 100 characters. */
        val headers: Map<String, String> = emptyMap(),
        /** Every address asked, first to last (the last is [finalUrl]); redirects through other hosts show here. */
        val hops: List<String> = emptyList(),
    ) : FetchResult {
        override fun toString() = "Ok(status=$status, bytes=${body.size}, truncated=$truncated)" // no address
    }

    /** [status] is set for [FetchProblem.HTTP_STATUS] and [FetchProblem.WRONG_TYPE], so callers can pause a host after 429. */
    data class Failed(val problem: FetchProblem, val status: Int? = null) : FetchResult {
        val failure: Failure get() = problem.failure
    }
}

/** Thrown inside OkHttp (and seen by Coil). The message is the problem's name only: never a host, address or path. */
class GuardedHttpException(val problem: FetchProblem, val status: Int? = null) : IOException(problem.name)
