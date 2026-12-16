package com.stashista.core.domain.net

import com.stashista.core.model.UrlSafety
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Source
import okio.buffer
import java.io.IOException
import java.io.InterruptedIOException
import java.net.InetAddress
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The rules GuardedHttp enforces. Tests may widen them to reach a local test server; the app uses the defaults. */
internal data class GuardRules(
    val allowedPorts: Set<Int> = setOf(80, 443),
    val isAllowedAddress: (InetAddress) -> Boolean = AddressPolicy::isPublic,
    /** Port for the https-first try of a plain link. */
    val httpsPortFor: (Int) -> Int = { if (it == 80) 443 else it },
    val timeoutMillis: (FetchKind) -> Long = { it.totalTimeoutMillis },
)

/**
 * The one client for pages, shop JSON, creators and pictures (SECURITY_PLAN 9). The AI provider has its own client.
 *
 * - Local and reserved addresses are refused in three places: the URL host (also IPv4 written as one number, in hex
 *   or octal, and IPv4 inside IPv6), a [Dns] that checks every answer, and a network interceptor that checks the
 *   address really connected to before any request byte is sent. OkHttp skips [Dns] for IP literals, hence the third.
 * - Ports 80 and 443 only. No proxy, no cookies, no cache, no `Referer`, no caller headers except cache validators.
 * - Redirects are followed here, at most [MAX_REDIRECTS], each hop checked again; never from `https` to `http`.
 * - A plain `http` link is tried over `https` first. Pages and pictures may then use `http`; shop JSON may not.
 * - Size caps count bytes after gzip is unpacked, while reading. The total time covers DNS, connect, redirects and body.
 * - Only the content types of each [FetchKind]. Errors are [FetchResult.Failed] values or [GuardedHttpException]s
 *   whose text is only the problem's name; nothing here logs.
 *
 * User agent (PLAN Q2): an ordinary Chrome-on-Android string in Chrome's reduced form, which names no phone model. Not a
 * crawler name, so some Instagram and Facebook previews will be missing.
 */
class GuardedHttp internal constructor(
    dns: Dns,
    private val rules: GuardRules,
    configure: (OkHttpClient.Builder) -> Unit,
) {
    constructor() : this(Dns.SYSTEM, GuardRules(), {})

    // Lazy: building the client loads the TLS stack, which the app must not do on the main thread at start-up.
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
        .dns(GuardedDns(dns, rules.isAllowedAddress))
        .proxy(Proxy.NO_PROXY) // a proxy would hide the real address from the third check
        .cookieJar(CookieJar.NO_COOKIES)
        .cache(null)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .addInterceptor(GuardInterceptor(rules))
        .addNetworkInterceptor(ConnectedAddressCheck(rules.isAllowedAddress, rules.allowedPorts))
        .also(configure)
        .build()
    }

    /**
     * Reads [url] as [kind]. May be called from the main thread; the work runs on OkHttp's threads and stops when the
     * caller is cancelled. A page longer than its cap returns its first bytes with `truncated = true`; JSON and
     * pictures over their cap fail with [FetchProblem.TOO_BIG].
     */
    suspend fun fetch(url: String, kind: FetchKind): FetchResult {
        val safe = UrlSafety.parse(url) ?: return FetchResult.Failed(FetchProblem.INVALID_URL)
        val httpUrl = safe.url.toHttpUrlOrNull() ?: return FetchResult.Failed(FetchProblem.INVALID_URL)
        val hops = HopLog()
        val call = newCall(Request.Builder().url(httpUrl).tag(HopLog::class.java, hops).build(), kind)
        return try {
            call.await { response -> read(response, kind, hops.urls.toList()) }
        } catch (e: IOException) {
            val guard = e.findGuard()
            FetchResult.Failed(guard?.problem ?: problemOf(e), guard?.status)
        }
    }

    /** For Coil's OkHttp network fetcher: every call is an [FetchKind.IMAGE] fetch with all the rules above. */
    fun imageCallFactory(): Call.Factory = object : Call.Factory {
        override fun newCall(request: Request): Call = this@GuardedHttp.newCall(request, FetchKind.IMAGE)
    }

    private fun newCall(request: Request, kind: FetchKind): Call =
        client.newCall(request.newBuilder().tag(FetchKind::class.java, kind).build()).apply {
            timeout().timeout(rules.timeoutMillis(kind), TimeUnit.MILLISECONDS)
        }

    private fun read(response: Response, kind: FetchKind, hops: List<String>): FetchResult.Ok {
        val body = response.body
        val buffer = Buffer()
        var truncated = false
        try {
            val source = body.source()
            while (source.read(buffer, READ_CHUNK) != -1L) Unit
        } catch (e: GuardedHttpException) {
            if (e.problem != FetchProblem.TOO_BIG || kind != FetchKind.PAGE) throw e
            truncated = true
        }
        return FetchResult.Ok(
            finalUrl = response.request.url.toString(),
            status = response.code,
            contentType = body.contentType()?.toString(),
            body = buffer.readByteArray(),
            truncated = truncated,
            headers = KEPT_HEADERS.mapNotNull { n -> response.header(n)?.let { n to it.take(100) } }.toMap(),
            hops = hops,
        )
    }

    private fun problemOf(e: IOException): FetchProblem = when (e) {
        is InterruptedIOException -> FetchProblem.TIMEOUT // also SocketTimeoutException
        is SSLException -> FetchProblem.TLS
        else -> FetchProblem.OFFLINE
    }

    companion object {
        const val MAX_REDIRECTS = 5
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36"
        private const val READ_CHUNK = 64L * 1024
    }
}

/** Finds our exception even when OkHttp wrapped it or added it as suppressed. */
private fun Throwable.findGuard(depth: Int = 0): GuardedHttpException? {
    if (this is GuardedHttpException) return this
    if (depth > 4) return null
    cause?.findGuard(depth + 1)?.let { return it }
    return suppressed.firstNotNullOfOrNull { it.findGuard(depth + 1) }
}

private suspend fun <T> Call.await(read: (Response) -> T): T = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                val value = try {
                    response.use(read)
                } catch (e: Throwable) {
                    cont.resumeWithException(e)
                    return
                }
                cont.resume(value)
            }
        },
    )
}

/** Second check: every DNS answer must be allowed; one inside answer refuses the whole name (rebinding). */
internal class GuardedDns(private val delegate: Dns, private val isAllowed: (InetAddress) -> Boolean) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        if (AddressPolicy.isLocalName(hostname.lowercase(Locale.ROOT).removeSuffix("."))) throw GuardedHttpException(FetchProblem.LOCAL_ADDRESS)
        val answers = delegate.lookup(hostname)
        if (answers.isEmpty()) throw UnknownHostException()
        if (!answers.all(isAllowed)) throw GuardedHttpException(FetchProblem.LOCAL_ADDRESS)
        return answers
    }
}

/** Third check, as a network interceptor: the socket's real address and port, before the request is written. */
internal class ConnectedAddressCheck(private val isAllowed: (InetAddress) -> Boolean, private val ports: Set<Int>) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val socket = chain.connection()?.route()?.socketAddress ?: throw GuardedHttpException(FetchProblem.LOCAL_ADDRESS)
        val address = socket.address ?: throw GuardedHttpException(FetchProblem.LOCAL_ADDRESS)
        if (!isAllowed(address)) throw GuardedHttpException(FetchProblem.LOCAL_ADDRESS)
        if (socket.port !in ports) throw GuardedHttpException(FetchProblem.BAD_PORT)
        return chain.proceed(chain.request())
    }
}

/** First check, the https-first try, hand-followed redirects, headers, content type and size cap. */
internal class GuardInterceptor(private val rules: GuardRules) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val kind = original.tag(FetchKind::class.java) ?: throw GuardedHttpException(FetchProblem.INVALID_URL)
        if (original.method != "GET" || original.body != null) throw GuardedHttpException(FetchProblem.INVALID_URL)
        gate(original.url, kind, allowCleartext = true)

        val log = original.tag(HopLog::class.java)
        val clean = Request.Builder().url(original.url).tag(FetchKind::class.java, kind).apply {
            log?.let { tag(HopLog::class.java, it) }
            KEPT_HEADERS.forEach { name -> original.header(name)?.let { header(name, it) } }
            header("User-Agent", GuardedHttp.USER_AGENT)
            header("Accept", kind.accept)
        }.build()

        if (!original.url.isHttps) {
            val https = original.url.newBuilder().scheme("https").port(rules.httpsPortFor(original.url.port)).build()
            try {
                return follow(chain, clean.newBuilder().url(https).build(), kind, log)
            } catch (e: IOException) {
                if (!kind.allowsCleartext || !worthPlainTry(e, chain)) throw e
            }
        }
        return follow(chain, clean, kind, log)
    }

    private fun worthPlainTry(e: IOException, chain: Interceptor.Chain): Boolean = when {
        chain.call().isCanceled() -> false // includes the total timeout
        e is GuardedHttpException -> e.problem == FetchProblem.INSECURE_REDIRECT
        e is SocketTimeoutException -> true // port 443 silently dropped
        e is InterruptedIOException -> false
        else -> true // refused, TLS failure, reset
    }

    private fun follow(chain: Interceptor.Chain, first: Request, kind: FetchKind, log: HopLog?): Response {
        var request = first
        var hops = 0
        log?.urls?.clear() // an https-first try that failed leaves nothing behind
        while (true) {
            log?.urls?.add(request.url.toString())
            gate(request.url, kind, allowCleartext = kind.allowsCleartext)
            val response = chain.proceed(request)
            val location = if (response.isRedirect) response.header("Location") else null
            if (location == null) return finish(response, kind)
            response.close()
            if (hops == GuardedHttp.MAX_REDIRECTS) throw GuardedHttpException(FetchProblem.TOO_MANY_REDIRECTS)
            val next = request.url.resolve(location) ?: throw GuardedHttpException(FetchProblem.INVALID_URL)
            if (request.url.isHttps && !next.isHttps) throw GuardedHttpException(FetchProblem.INSECURE_REDIRECT)
            request = request.newBuilder().url(next).build()
            hops++
        }
    }

    /** First check: the URL itself, before any lookup or connection. */
    private fun gate(url: HttpUrl, kind: FetchKind, allowCleartext: Boolean) {
        if (UrlSafety.parse(url.toString()) == null) throw GuardedHttpException(FetchProblem.INVALID_URL)
        if (url.port !in rules.allowedPorts) throw GuardedHttpException(FetchProblem.BAD_PORT)
        val host = url.host.lowercase(Locale.ROOT).removeSuffix(".")
        if (AddressPolicy.isLocalName(host)) throw GuardedHttpException(FetchProblem.LOCAL_ADDRESS)
        when (val literal = AddressPolicy.literal(host)) {
            AddressPolicy.Literal.NotLiteral -> Unit
            AddressPolicy.Literal.Invalid -> throw GuardedHttpException(FetchProblem.INVALID_URL)
            is AddressPolicy.Literal.Address ->
                if (!rules.isAllowedAddress(literal.address)) throw GuardedHttpException(FetchProblem.LOCAL_ADDRESS)
        }
        if (!url.isHttps && !allowCleartext) throw GuardedHttpException(FetchProblem.CLEARTEXT)
    }

    private fun finish(response: Response, kind: FetchKind): Response {
        val body = response.body
        val problem = when {
            !response.isSuccessful && kind != FetchKind.PAGE -> FetchProblem.HTTP_STATUS
            !kind.accepts(body.contentType()) -> FetchProblem.WRONG_TYPE
            kind != FetchKind.PAGE && body.contentLength() > kind.maxBytes -> FetchProblem.TOO_BIG
            else -> null
        }
        if (problem != null) {
            response.close()
            throw GuardedHttpException(problem, response.code)
        }
        return response.newBuilder().body(CappedBody(body, kind.maxBytes)).build()
    }

    private companion object {
        /** Only cache validators from the caller (Coil). Everything else is dropped: cookies, Referer, Authorization… */
        val KEPT_HEADERS = listOf("Cache-Control", "If-None-Match", "If-Modified-Since")
    }
}

/** The address of every hop of one fetch, first request to last, in order. Callers read it through [FetchResult.Ok.hops]. */
internal class HopLog {
    val urls = java.util.concurrent.CopyOnWriteArrayList<String>()
}

/** Counts unpacked bytes while they are read and fails on the first byte past [max]. */
private class CappedBody(private val delegate: ResponseBody, max: Long) : ResponseBody() {
    private val source: BufferedSource = CappedSource(delegate.source(), max).buffer()

    override fun contentType() = delegate.contentType()
    override fun contentLength() = delegate.contentLength()
    override fun source(): BufferedSource = source
}

private class CappedSource(delegate: Source, private val max: Long) : ForwardingSource(delegate) {
    private var total = 0L

    override fun read(sink: Buffer, byteCount: Long): Long {
        if (total >= max) {
            if (delegate.read(Buffer(), 1) == -1L) return -1
            throw GuardedHttpException(FetchProblem.TOO_BIG)
        }
        val n = delegate.read(sink, minOf(byteCount, max - total))
        if (n > 0) total += n
        return n
    }
}
