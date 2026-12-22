package com.stashista.app

import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PinnedAiClientTest {
    /** Runs [url] through the real interceptor with a network that always answers, and tells whether it got through. */
    private fun passes(url: String): Boolean {
        val client = OkHttpClient.Builder().addInterceptor(PinnedAiClient.HostPin)
            .addInterceptor(Interceptor { c -> Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(200).message("ok").build() })
            .build()
        return try {
            client.newCall(Request.Builder().url(url).build()).execute().close()
            true
        } catch (e: java.io.IOException) {
            false
        }
    }

    @Test fun onlyTheListedCompaniesOverHttpsOn443Pass() {
        assertTrue(passes("https://api.groq.com/openai/v1/models"))
        assertTrue(passes("https://api.groq.com:443/openai/v1/models"))
        assertTrue(passes("https://api.cloudflare.com/client/v4/accounts/a/ai/v1/chat/completions"))
        assertTrue(passes("https://openrouter.ai/api/v1/chat/completions"))
        assertTrue(passes("https://generativelanguage.googleapis.com/v1beta/models/m:generateContent"))
    }

    @Test fun otherHostSchemeOrPortIsRefused() {
        for (u in listOf(
            "https://evil.example/openai/v1/models", "https://api.groq.com.evil.example/x", "https://groq.com/x", "https://eu.openrouter.ai/x", "https://www.googleapis.com/x", "http://generativelanguage.googleapis.com/x", "http://openrouter.ai/x",
            "http://api.groq.com/x", "http://api.groq.com:80/x", "https://api.groq.com:8443/x", "https://user@evil.example/x",
        )) assertFalse(u, passes(u))
    }

    @Test fun clientSettingsArePinned() {
        val c = PinnedAiClient.create()
        assertFalse(c.followRedirects); assertFalse(c.followSslRedirects)
        assertEquals(null, c.cache)
        assertEquals(okhttp3.CookieJar.NO_COOKIES, c.cookieJar)
        assertEquals(10_000, c.connectTimeoutMillis); assertEquals(60_000, c.callTimeoutMillis)
    }
}
