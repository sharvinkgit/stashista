package com.stashista.core.model

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** SECURITY_PLAN 2.1: every received link is hostile until [UrlSafety.parse] accepts it. */
class UrlSafetyTest {

    private fun rejected(text: String) = assertNull(UrlSafety.parse(text), "should reject: $text")
    private fun accepted(text: String) = assertNotNull(UrlSafety.parse(text), "should accept: $text")

    @Test
    fun acceptsPlainWebAddresses() {
        val safe = accepted("https://example.com/a?b=c#d")
        assertEquals("https://example.com/a?b=c#d", safe.url)
        assertEquals("example.com", safe.host)
        assertEquals("example.com", safe.displayHost)
        accepted("http://example.com")
        accepted("HTTPS://Example.COM/Path")
        assertEquals("example.com", UrlSafety.parse("HTTPS://Example.COM/Path")?.host)
        accepted("https://example.com/path@not-user-info")
        accepted("https://example.com/?q=a@b")
    }

    @Test
    fun onlyHttpAndHttps() {
        listOf(
            "javascript:alert(1)", "JaVaScRiPt:alert(1)", "javascript://example.com/%0Aalert(1)",
            "intent://scan/#Intent;scheme=zxing;package=com.evil;end", "file:///data/data/com.stashista/databases/x.db",
            "content://com.stashista.provider/x", "data:text/html,<script>alert(1)</script>", "ftp://example.com/x",
            "stashista://open", "mailto:a@example.com", "//example.com/x", "example.com", "https:example.com",
            "https:/example.com", "", " ",
        ).forEach(::rejected)
    }

    @Test
    fun userInfoIsRejected() {
        rejected("https://google.com@evil.example/")
        rejected("https://user:pass@example.com/")
        rejected("https:///google.com@evil.example/")
        rejected("https://@example.com/")
        rejected("https://www.paypal.com%40evil.example/") // encoded @ in the host is not a valid host
    }

    @Test
    fun userInfoCanBeRemovedAfterAWarning() {
        assertEquals("https://evil.example/x", UrlSafety.withoutUserInfo("https://google.com@evil.example/x")?.url)
        assertEquals("evil.example", UrlSafety.withoutUserInfo("https://a:b@evil.example/")?.displayHost)
        assertEquals("https://example.com/", UrlSafety.withoutUserInfo("https://example.com/")?.url)
        assertNull(UrlSafety.withoutUserInfo("javascript:alert(1)"))
    }

    @Test
    fun hiddenCharactersSpacesAndBackslashesAreRejected() {
        listOf(
            "\u0000", "\u0007", "\t", "\n", "\r", "\u007F", "\u0085", " ", " ", "\\",
            "‮", "‪", "⁦", "⁩", "‎", "‏", "﻿", "​", " ",
        ).forEach { bad ->
            rejected("https://example.com/a${bad}b")
            rejected("https://exam${bad}ple.com/")
        }
        rejected("https:\\\\evil.example")
        rejected("https://example.com\\@evil.example/")
    }

    @Test
    fun lengthIsCapped() {
        val base = "https://example.com/"
        accepted(base + "a".repeat(UrlSafety.MAX_LENGTH - base.length))
        rejected(base + "a".repeat(UrlSafety.MAX_LENGTH - base.length + 1))
        rejected(base + "a".repeat(10_000_000)) // returns at once, nothing is parsed
    }

    @Test
    fun needsARealHost() {
        listOf("https://", "https:///path", "http://foo", "https://.com", "https://a..b/", "https://-/").forEach(::rejected)
        accepted("http://localhost:8080/x")
        accepted("http://192.168.1.1/")
        accepted("http://[::1]/")
    }

    @Test
    fun mixedScriptHostsAreShownInTheirXnForm() {
        val mixed = accepted("https://аpple.com/") // Cyrillic а, then Latin
        assertTrue(mixed.host.startsWith("xn--"), mixed.host)
        assertEquals(mixed.host, mixed.displayHost)

        val lookalike = accepted("https://аррӏе.com/") // all Cyrillic, but reads as "apple"
        assertTrue(lookalike.displayHost.startsWith("xn--"), lookalike.displayHost)

        val greek = accepted("https://ορο.com/") // all Greek letters that read as Latin
        assertTrue(greek.displayHost.startsWith("xn--"), greek.displayHost)

        val tld = accepted("https://apple.соm/") // Cyrillic TLD
        assertTrue(tld.displayHost.contains("xn--"), tld.displayHost)
    }

    @Test
    fun singleScriptHostsAreShownAsWritten() {
        val russian = accepted("https://пример.рф/")
        assertEquals("xn--e1afmkfd.xn--p1ai", russian.host)
        assertEquals("пример.рф", russian.displayHost)
        assertEquals("bücher.de", accepted("https://bücher.de/").displayHost)
        assertEquals("xn--bcher-kva.de", accepted("https://bücher.de/").host)
        assertEquals("मेरा.भारत", accepted("https://मेरा.भारत/").displayHost)
        assertEquals("日本語ドメイン.jp", accepted("https://日本語ドメイン.jp/").displayHost) // Han + Katakana is normal
    }

    @Test
    fun fuzzNeverThrowsAndAcceptedUrlsAreClean() {
        val random = Random(20261215)
        val pieces = listOf(
            "https://", "http://", "javascript:", "@", ":", "/", "\\", "?", "#", "%", "%40", "%0A", ".", "..", "example",
            "com", "xn--", "а", "ӏ", "‮", "‍", "\u0000", " ", "\n", "localhost", "[::1]", "8080", "😀", "user:pw",
        )
        repeat(5_000) {
            val text = buildString { repeat(random.nextInt(1, 12)) { append(pieces[random.nextInt(pieces.size)]) } }
            val safe = UrlSafety.parse(text) ?: return@repeat
            assertTrue(safe.url.startsWith("http://") || safe.url.startsWith("https://"), safe.url)
            assertTrue(safe.url.length <= UrlSafety.MAX_LENGTH)
            assertTrue(safe.url.none { it.isISOControl() || it.isWhitespace() || it == '\\' || it in "‪‫‬‭‮‎‏﻿" }, safe.url)
            assertTrue('@' !in safe.host && safe.host.isNotEmpty(), safe.host)
            assertEquals(safe, UrlSafety.parse(safe.url), "parsing the result again gives the same result: $text")
        }
    }
}
