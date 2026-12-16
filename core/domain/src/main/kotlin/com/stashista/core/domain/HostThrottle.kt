package com.stashista.core.domain

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Politeness for background reading (PARITY G16, SECURITY_PLAN 9.3): one request per host at a time, the next one
 * [minIntervalMillis] after the last one ended, and a pause after the site answered 429 or 403. Suspends; never blocks
 * a thread. Ported from v1.2 `HostThrottle`; the clock is now monotonic and can be replaced in tests.
 *
 * Callers decide which work is throttled (creators, shop ranges, price refresh), as in v1.2. Pictures shown on screen
 * are not throttled.
 */
class HostThrottle(
    private val minIntervalMillis: Long = 1_000L,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {

    private class HostState {
        val mutex = Mutex()

        @Volatile
        var nextAllowedAt = Long.MIN_VALUE

        @Volatile
        var blockedUntil = Long.MIN_VALUE
    }

    private val hosts = ConcurrentHashMap<String, HostState>()

    private fun state(host: String) = hosts.getOrPut(host.lowercase(Locale.ROOT)) { HostState() }

    /** True while [host] is pausing after a rate limit or bot wall. */
    fun isBlocked(host: String): Boolean = now() < state(host).blockedUntil

    /** Remembers that [host] answered 429 or 403: no requests for [forMillis]. A shorter pause never shortens a longer one. */
    fun block(host: String, forMillis: Long) {
        val s = state(host)
        synchronized(s) { s.blockedUntil = maxOf(s.blockedUntil, now() + forMillis) }
    }

    /** Runs [block] once the host's turn has come. Returns null, without running it, while the host is blocked. */
    suspend fun <T> run(host: String, block: suspend () -> T): T? {
        val s = state(host)
        if (now() < s.blockedUntil) return null
        return s.mutex.withLock {
            val start = now()
            if (start < s.nextAllowedAt) delay(s.nextAllowedAt - start) // compare first: MIN_VALUE minus a time overflows
            if (now() < s.blockedUntil) return@withLock null
            try {
                block()
            } finally {
                s.nextAllowedAt = now() + minIntervalMillis
            }
        }
    }
}
