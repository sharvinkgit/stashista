package com.stashista.app

import com.stashista.core.ai.AiService
import okhttp3.CookieJar
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The AI client (SECURITY_PLAN 9): https to the hosts of [AiService] on port 443 and nothing else, no redirects, no cookies, no cache.
 * It is not [com.stashista.core.domain.net.GuardedHttp], which is for pages and never carries a key.
 */
internal object PinnedAiClient {
    val HOSTS: Set<String> = AiService.entries.map { it.host }.toSet()

    fun create(): OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .cookieJar(CookieJar.NO_COOKIES)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(HostPin)
        .build()

    /** An application interceptor: it runs before anything is sent, so the key never leaves for another address. */
    object HostPin : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val url = chain.request().url
            if (url.scheme != "https" || url.host !in HOSTS || url.port != 443) throw IOException("AI address refused")
            return chain.proceed(chain.request())
        }
    }
}
