package com.stashista.feature.browser

import android.content.Intent
import com.stashista.core.model.fake.FakeAppServices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Links that leave the browser (PARITY K08, SECURITY_PLAN 8). A page's intent is never started: a new ACTION_VIEW is
 * built from the address and app name only, after a tap and a question.
 */
@RunWith(RobolectricTestRunner::class)
class BrowserIntentRebuildTest {
    private val own = "com.stashista.app"

    private fun app(url: String) = (ExternalLinks.parse(url, own) as ExternalLink.App).target
    private fun rebuilt(url: String): Intent = ExternalLinks.intentFor(app(url))!!

    private fun assertOnlyDataAndPackage(intent: Intent) {
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertNull("extras", intent.extras)
        assertEquals("flags", 0, intent.flags)
        assertNull("component", intent.component)
        assertNull("selector", intent.selector)
        assertNull("clip data", intent.clipData)
        assertNull("type", intent.type)
        assertEquals(setOf(Intent.CATEGORY_BROWSABLE), intent.categories)
    }

    @Test fun anIntentLinkLosesItsExtrasFlagsComponentAndSelector() {
        val attack = "intent://open/x#Intent;scheme=whatsapp;package=com.whatsapp;component=com.whatsapp/.PrivateActivity;" +
            "action=android.intent.action.SEND;type=text/plain;launchFlags=0x10000003;S.secret=1;B.admin=true;" +
            "SEL;action=android.intent.action.MAIN;component=com.whatsapp/.Other;end"
        val intent = rebuilt(attack)
        assertOnlyDataAndPackage(intent)
        assertEquals("whatsapp://open/x", intent.dataString)
        assertEquals("com.whatsapp", intent.`package`)
        assertEquals(0, intent.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION))
    }

    @Test fun plainAppLinksBecomeDataOnly_k08() {
        listOf("tel:+919876543210", "mailto:hello@shop.example", "market://details?id=com.example.app", "whatsapp://send?text=hi").forEach {
            val intent = rebuilt(it)
            assertOnlyDataAndPackage(intent)
            assertEquals(it, intent.dataString)
            assertNull(intent.`package`)
        }
    }

    @Test fun ourOwnAppIsNeverATarget() {
        assertNull(ExternalLinks.parse("intent://l/1abcz#Intent;scheme=stashista;package=com.stashista.app;end", own))
        assertNull(ExternalLinks.parse("intent://x#Intent;scheme=myscheme;package=com.stashista.app;end", own))
        assertNull(ExternalLinks.parse("stashista://l/1abcz", own))
    }

    @Test fun dangerousSchemesNeverLeave() {
        listOf(
            "javascript:alert(1)", "file:///data/data/com.stashista.app/databases/stash.db", "content://com.stashista.app.files/x",
            "data:text/html,<script>1</script>", "intent://x#Intent;scheme=file;end", "intent://x#Intent;scheme=content;end",
            "intent://x#Intent;scheme=javascript;end", "intent:#Intent;action=android.intent.action.MAIN;end",
            "android-app://com.example/https/x", "about:config", "blob:https://a.example/1",
        ).forEach { assertNull(it, ExternalLinks.parse(it, own)) }
    }

    @Test fun malformedOrHugeLinksAreRefused() {
        listOf(
            "intent://x#Intent;scheme=myapp;package=not a package;end", "intent://x#Intent;scheme=myapp;package=..;end",
            "intent://x#Intent;launchFlags=zz;end", "tel:" + "1".repeat(3_000), "tel:1\n2", "my app:x", "1tel:x", ":x", "",
        ).forEach { assertNull(it, ExternalLinks.parse(it, own)) }
    }

    @Test fun aFallbackMustBeASafeWebLink() {
        assertEquals("https://shop.example/app", app("intent://x#Intent;scheme=myapp;S.browser_fallback_url=https%3A%2F%2Fshop.example%2Fapp;end").fallbackUrl)
        listOf("javascript%3Aalert(1)", "file%3A%2F%2F%2Fsdcard", "https%3A%2F%2Fgoogle.com%40evil.example%2F", "intent%3A%2F%2Fx").forEach {
            assertNull(it, app("intent://x#Intent;scheme=myapp;package=com.example.app;S.browser_fallback_url=$it;end").fallbackUrl)
        }
    }

    @Test fun anIntentForAWebAddressWithoutAnAppLoadsHere() {
        assertEquals(ExternalLink.Web("https://shop.example/p"), ExternalLinks.parse("intent://shop.example/p#Intent;scheme=https;end", own))
        assertNull(ExternalLinks.parse("intent://google.com@evil.example/#Intent;scheme=https;end", own))
        // With an app named, the web address goes to that app only.
        val target = app("intent://www.instagram.com/p/1#Intent;scheme=https;package=com.instagram.android;end")
        assertEquals("com.instagram.android", ExternalLinks.intentFor(target)!!.`package`)
    }

    @Test fun openingTriesTheAppThenTheFallbackThenTheStore_k08() {
        val started = mutableListOf<Intent>()
        val target = app("intent://scan/#Intent;scheme=zxing;package=com.google.zxing.client.android;S.browser_fallback_url=https%3A%2F%2Fzxing.example%2F;end")
        assertEquals(ExternalResult.Opened, ExternalLinks.open(target) { started += it; true })
        assertEquals(ExternalResult.LoadFallback("https://zxing.example/"), ExternalLinks.open(target) { started += it; false })

        val noFallback = target.copy(fallbackUrl = null)
        started.clear()
        assertEquals(ExternalResult.Opened, ExternalLinks.open(noFallback) { started += it; it.dataString!!.startsWith("market:") })
        val store = started.last()
        assertOnlyDataAndPackage(store)
        assertEquals("market://details?id=com.google.zxing.client.android", store.dataString)

        assertEquals(ExternalResult.NotFound, ExternalLinks.open(noFallback) { false })
        assertEquals(ExternalResult.NotFound, ExternalLinks.open(app("tel:123")) { false })
    }

    @Test fun anIntentWithAnAppButNoAddressOnlyOffersTheStore() {
        val target = app("intent:#Intent;package=com.example.app;end")
        assertNull(ExternalLinks.intentFor(target))
        val started = mutableListOf<Intent>()
        ExternalLinks.open(target) { started += it; true }
        assertEquals(listOf("market://details?id=com.example.app"), started.map { it.dataString })
    }

    @Test fun anotherAppIsOfferedOnlyAfterATap() {
        assertEquals(Navigation.Block, NavigationPolicy.decide("tel:123", isMainFrame = true, hasGesture = false, ownPackage = own))
        assertEquals(Navigation.Block, NavigationPolicy.decide("intent://x#Intent;scheme=myapp;end", isMainFrame = true, hasGesture = false, ownPackage = own))
        assertTrue(NavigationPolicy.decide("tel:123", isMainFrame = true, hasGesture = true, ownPackage = own) is Navigation.Ask)
        assertTrue(NavigationPolicy.decide("tel:123", isMainFrame = false, hasGesture = true, ownPackage = own) is Navigation.Ask)
    }

    @Test fun theViewModelAsksFirst_andStartsOnlyTheRebuiltIntent() {
        val vm = BrowserViewModel(FakeAppServices())
        val target = app("intent://chat#Intent;scheme=myapp;package=com.example.chat;S.extra=x;end")
        vm.askExternal(target)
        assertEquals(target, vm.external.value)
        vm.dismissExternal()
        val started = mutableListOf<Intent>()
        assertNull(vm.confirmExternal { started += it; true }) // nothing was asked, nothing starts
        assertTrue(started.isEmpty())

        vm.askExternal(target)
        assertNull(vm.confirmExternal { started += it; false })
        assertEquals(BrowserNotice.NoApp, vm.notice.value)
        assertOnlyDataAndPackage(started.first())
        assertNull(vm.external.value)
    }
}
