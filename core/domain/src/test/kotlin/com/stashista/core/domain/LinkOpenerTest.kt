package com.stashista.core.domain

import com.stashista.core.model.Failure
import com.stashista.core.model.LinkOpener
import com.stashista.core.model.OpenWith
import com.stashista.core.model.Outcome
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PARITY E15, E16, E17 and SECURITY_PLAN 2.1: opening and sharing treat the address as untrusted. */
class LinkOpenerTest {
    private class FakeLauncher : LinkLauncher {
        override fun openOther(kind: com.stashista.core.model.LinkKind, uri: String, mime: String?) = false

        val calls = mutableListOf<String>()
        var installed = setOf<String>()
        var externalWorks = true
        var shareWorks = true
        override fun viewInApp(url: String, packageName: String): Boolean {
            calls += "app:$packageName:$url"
            return packageName in installed
        }
        override fun viewExternal(url: String): Boolean { calls += "external:$url"; return externalWorks }
        override fun share(text: String, subject: String?): Boolean { calls += "share:$text|$subject"; return shareWorks }
    }

    private val launcher = FakeLauncher()
    private val browser = mutableListOf<String>()
    private var browserWorks = true
    private var appsOn = true
    private val opener: LinkOpener = DefaultLinkOpener(launcher, { browser += it; browserWorks }, { appsOn })

    private val reel = "https://www.instagram.com/reel/ABC123/"
    private val video = "https://www.youtube.com/watch?v=abc"

    @Test
    fun plainSitesOpenInTheInAppBrowser() {
        assertEquals(Outcome.Ok(Unit), opener.open("https://example.com/a"))
        assertEquals(listOf("https://example.com/a"), browser)
        assertTrue(launcher.calls.isEmpty())
    }

    @Test
    fun socialLinksOpenTheirOwnAppWhenInstalled() {
        launcher.installed = setOf("com.instagram.android", "com.google.android.youtube", "com.twitter.android")
        assertEquals(Outcome.Ok(Unit), opener.open(reel))
        assertEquals(Outcome.Ok(Unit), opener.open(video))
        assertEquals(Outcome.Ok(Unit), opener.open("https://x.com/someone/status/1"))
        assertEquals(
            listOf("app:com.instagram.android:$reel", "app:com.google.android.youtube:$video", "app:com.twitter.android:https://x.com/someone/status/1"),
            launcher.calls,
        )
        assertTrue(browser.isEmpty())
    }

    @Test
    fun everySocialAppHasAPackage() {
        assertEquals(com.stashista.core.model.FolderNormalizer.SOCIAL_APPS.toSet(), DefaultLinkOpener.APP_PACKAGES.keys)
    }

    @Test
    fun withoutTheAppInstagramGoesToTheExternalBrowserAndOthersToTheInAppBrowser() {
        opener.open(reel)
        assertEquals(listOf("app:com.instagram.android:$reel", "external:$reel"), launcher.calls)
        launcher.calls.clear()
        opener.open(video)
        assertEquals(listOf("app:com.google.android.youtube:$video"), launcher.calls)
        assertEquals(listOf(video), browser)
    }

    @Test
    fun theSettingTurnsAppsOff() {
        launcher.installed = setOf("com.google.android.youtube")
        appsOn = false
        opener.open(video)
        assertTrue(launcher.calls.isEmpty())
        assertEquals(listOf(video), browser)
    }

    @Test
    fun externalBrowserNeverUsesTheInAppBrowser() {
        assertEquals(Outcome.Ok(Unit), opener.open("https://example.com/a", OpenWith.EXTERNAL_BROWSER))
        assertEquals(listOf("external:https://example.com/a"), launcher.calls)
        assertTrue(browser.isEmpty())
        launcher.externalWorks = false
        assertEquals(Outcome.Failed(Failure.NOT_FOUND), opener.open("https://example.com/a", OpenWith.EXTERNAL_BROWSER))
    }

    @Test
    fun aFailingInAppBrowserFallsBackToAnotherApp() {
        browserWorks = false
        assertEquals(Outcome.Ok(Unit), opener.open("https://example.com/a"))
        assertEquals(listOf("external:https://example.com/a"), launcher.calls)
        launcher.externalWorks = false
        assertEquals(Outcome.Failed(Failure.NOT_FOUND), opener.open("https://example.com/a"))
    }

    @Test
    fun bareAddressesGetHttps() {
        opener.open("example.com/a")
        assertEquals(listOf("https://example.com/a"), browser)
    }

    @Test
    fun addressesThatAreNotSafeWebLinksAreRefusedAndNothingIsLaunched() {
        val bad = listOf(
            "javascript:alert(1)", "intent://x#Intent;scheme=http;end", "file:///sdcard/a", "content://x/y",
            "ftp://example.com/a", "http://", "", "   ", "not a link", "https://user:pw@example.com/",
            "https://exa mple.com/", "https://example.com/‮a", "https://example.com\\@evil.example/",
            "https://" + "a".repeat(2_100) + ".com",
        )
        for (text in bad) {
            for (with in OpenWith.entries) {
                assertEquals(Outcome.Failed(Failure.INVALID_LINK), opener.open(text, with), "open $text")
            }
            assertEquals(Outcome.Failed(Failure.INVALID_LINK), opener.sharePlain(text, "t"), "share $text")
        }
        assertTrue(launcher.calls.isEmpty())
        assertTrue(browser.isEmpty())
    }

    @Test
    fun plainShareIsTitleThenAddressWithTheTitleAsSubject() {
        assertEquals(Outcome.Ok(Unit), opener.sharePlain("https://example.com/a", "  A page "))
        assertEquals(Outcome.Ok(Unit), opener.sharePlain("https://example.com/a", null))
        assertEquals(Outcome.Ok(Unit), opener.sharePlain("https://example.com/a", "  "))
        assertEquals(
            listOf("share:A page\nhttps://example.com/a|A page", "share:https://example.com/a|null", "share:https://example.com/a|null"),
            launcher.calls,
        )
    }

    @Test
    fun shareWithNoAppIsAFailureNotACrash() {
        launcher.shareWorks = false
        assertEquals(Outcome.Failed(Failure.NOT_FOUND), opener.sharePlain("https://example.com/a", "t"))
    }
}
