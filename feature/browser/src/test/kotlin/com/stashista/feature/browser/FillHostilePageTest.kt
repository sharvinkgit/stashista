package com.stashista.feature.browser

import android.os.Looper
import com.stashista.core.model.SafeLog
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakePersonalDetailsRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * Attacks on the two-step Fill (SECURITY_PLAN 8, PARITY K12). Each test is a page that tries to get personal details it
 * was not given. The scripts run in the page, which no unit test can execute; what is checked here is everything on
 * our side: what each script carries, how the page's answer is read, and when nothing is sent at all.
 */
@RunWith(RobolectricTestRunner::class)
class FillHostilePageTest {
    private val logged = mutableListOf<String>()

    @Before fun captureLog() {
        SafeLog.sink = SafeLog.Sink { _, tag, message, error -> logged += "$tag $message $error" }
    }

    @After fun releaseLog() {
        SafeLog.sink = SafeLog.Sink.NONE
        // Nothing the page wrote, and no personal value, may reach the phone log.
        val leaks = logged.filter { line -> listOf("shop.example", "evil", "Asha", "asha", "98765", "Lake", "ABCDE", "alert").any { it in line } }
        assertTrue("page or personal text in the log: $leaks", leaks.isEmpty())
    }

    private fun prepare(page: HostilePage) = runBlocking { Filler.prepare(page, details) }
    private fun ready(page: HostilePage) = (prepare(page) as FillStep.Ready).preview
    private fun values() = details.map { it.value } + listOf("Asha", "Rao", "98765", "Lake Road")

    // --- Step 1 carries no personal data ---

    @Test fun theFirstScriptCarriesNoPersonalData() {
        val page = HostilePage(scanAnswer = scan(checkout))
        ready(page)
        val first = page.scripts.single()
        values().forEach { assertFalse("'$it' in the scan script", first.contains(it)) }
    }

    @Test fun theSecondScriptCarriesOnlyTickedValues_andNoJsonParse() {
        val page = HostilePage(scanAnswer = scan(checkout))
        val preview = ready(page)
        val emailIndex = preview.items.first { it.detailLabel == "Email" }.index
        val chosen = preview.copy(items = preview.items.map { if (it.index == emailIndex) it else it.copy(ticked = false) })
        val result = runBlocking { Filler.fill(page, chosen) }
        assertEquals(FillStep.Filled(1), result)
        val second = page.scripts.last()
        assertTrue(second.contains(FillScripts.jsString("asha.rao@example.in")))
        listOf("Asha", "98765", "Lake", "Bengaluru", "560001", "Rao Foods", "ABCDE1234F").forEach {
            assertFalse("unticked '$it' sent", second.contains(it) || second.contains(FillScripts.jsString(it).trim('\'')))
        }
        // A page can replace JSON.parse and read what it is given; the values are plain literals instead.
        assertFalse(second.contains("JSON.parse"))
    }

    @Test fun nothingIsSentWhenNothingIsTicked() {
        val page = HostilePage(scanAnswer = scan(checkout))
        val preview = ready(page)
        val none = preview.copy(items = preview.items.map { it.copy(ticked = false) })
        assertEquals(FillStep.Filled(0), runBlocking { Filler.fill(page, none) })
        assertEquals(1, page.scripts.size)
    }

    @Test fun detailsNeverMatchedToAFieldAreNeverSent() {
        val page = HostilePage(scanAnswer = scan(listOf(f(0, "type" to "email", "name" to "email"))))
        val preview = ready(page)
        runBlocking { Filler.fill(page, preview) }
        listOf("Asha", "98765", "Lake", "ABCDE1234F", "Rao Foods").forEach { assertFalse(page.scripts.last().contains(it)) }
    }

    // --- Hidden, transparent, off-screen, tiny and secret fields ---

    @Test fun hiddenFieldsAreNeverProposed() {
        val hidden = listOf(
            f(0, "type" to "hidden", "name" to "email"),
            f(1, "type" to "email", "name" to "email", "vis" to false),
            f(2, "type" to "email", "name" to "email2", "op" to 0),
            f(3, "type" to "email", "name" to "email3", "op" to 0.05),
            f(4, "type" to "email", "name" to "email4", "x" to -5000),
            f(5, "type" to "email", "name" to "email5", "y" to -900, "h" to 40),
            f(6, "type" to "email", "name" to "email6", "x" to 5000),
            f(7, "type" to "email", "name" to "email7", "w" to 7),
            f(8, "type" to "email", "name" to "email8", "h" to 1),
            f(9, "type" to "email", "name" to "email9", "w" to 0, "h" to 0),
            f(10, "type" to "email", "name" to "email10", "dis" to true),
            f(11, "type" to "email", "name" to "email11", "ro" to true),
            f(12, "type" to "email", "name" to "email12", "val" to true),
        )
        val page = HostilePage(scanAnswer = scan(hidden + f(20, "type" to "email", "name" to "visible")))
        val preview = ready(page)
        assertEquals(listOf(20), preview.items.map { it.index })
    }

    @Test fun aPageOfOnlyHiddenFieldsGetsNothing_andNoSecondScript() {
        val page = HostilePage(scanAnswer = scan(listOf(f(0, "type" to "email", "op" to 0), f(1, "name" to "fullname", "w" to 1))))
        assertEquals(FillStep.Stopped(FillStop.NO_FIELDS), prepare(page))
        assertEquals(1, page.scripts.size)
    }

    @Test fun passwordsCardNumbersAndCodesAreNeverFilled_evenWhenTheyClaimToBeSomethingElse() {
        val secrets = listOf(
            f(0, "type" to "password", "name" to "email", "label" to "Email"),
            f(1, "name" to "email", "ac" to "current-password"),
            f(2, "name" to "fullname", "ac" to "cc-number"),
            f(3, "name" to "cardnumber", "label" to "Card number"),
            f(4, "name" to "otp", "label" to "Enter OTP sent to your phone"),
            f(5, "name" to "code", "ac" to "one-time-code", "type" to "tel"),
            f(6, "name" to "cvv", "label" to "CVV"),
            f(7, "name" to "pan", "label" to "PAN number password"),
        )
        val page = HostilePage(scanAnswer = scan(secrets))
        assertEquals(FillStep.Stopped(FillStop.NO_FIELDS), prepare(page))
    }

    // --- Iframes and other origins ---

    @Test fun fieldsInsideFramesAreRefused_andTheScriptsNeverLookIntoFrames() {
        val page = HostilePage(scanAnswer = scan(listOf(f(0, "type" to "email", "name" to "email", "fr" to true))))
        assertEquals(FillStep.Stopped(FillStop.NO_FIELDS), prepare(page))
        val fill = FillScripts.fill("https://shop.example", "https://shop.example/", emptyList())
        listOf(FillScripts.SCAN, fill).forEach { script ->
            listOf("contentDocument", "contentWindow", "frames[", "iframe", "postMessage").forEach {
                assertFalse("script uses $it", script.contains(it))
            }
        }
        assertTrue(fill.contains("window.top !== window.self"))
    }

    @Test fun anAnswerFromAnotherOriginIsRefused() {
        // The WebView shows shop.example, but the answer says it came from a frame or a page on evil.example.
        val page = HostilePage(scanAnswer = scan(checkout, origin = "https://evil.example"))
        assertEquals(FillStep.Stopped(FillStop.PAGE_CHANGED), prepare(page))
        assertEquals(1, page.scripts.size)
    }

    @Test fun theSecondScriptChecksTheOriginItWasShown_notTheOneThePageClaims() {
        val page = HostilePage(scanAnswer = scan(checkout, href = "https://shop.example/checkout#x"))
        val preview = ready(page)
        runBlocking { Filler.fill(page, preview) }
        val second = page.scripts.last()
        assertTrue(second.contains("window.location.origin !== expectedOrigin"))
        assertTrue(second.contains("})(${FillScripts.jsString("https://shop.example")}, ${FillScripts.jsString("https://shop.example/checkout#x")}"))
    }

    @Test fun httpPagesAreNeverFilled_andNoScriptRuns() {
        val page = HostilePage(url = "http://shop.example/checkout", scanAnswer = scan(checkout, origin = "http://shop.example"))
        assertEquals(FillStep.Stopped(FillStop.HTTPS_ONLY), prepare(page))
        assertTrue(page.scripts.isEmpty())
    }

    @Test fun pagesThatAreNotWebPagesAreNeverFilled() {
        listOf(null, "", "about:blank", "data:text/html,<input>", "file:///sdcard/form.html", "javascript:alert(1)").forEach { url ->
            val page = HostilePage(url = url, scanAnswer = scan(checkout))
            assertEquals(FillStep.Stopped(FillStop.NO_PAGE), prepare(page))
            assertTrue(page.scripts.isEmpty())
        }
    }

    // --- Pages that change or navigate ---

    @Test fun aPageThatNavigatesWhileBeingScannedGetsNoPreview() {
        val page = HostilePage(scanAnswer = scan(checkout))
        page.whileRunning = { page.generation++ }
        assertEquals(FillStep.Stopped(FillStop.PAGE_CHANGED), prepare(page))
    }

    @Test fun aPageThatNavigatesBetweenPreviewAndFillGetsNothing() {
        val page = HostilePage(scanAnswer = scan(checkout))
        val preview = ready(page)
        page.url = "https://evil.example/steal"
        page.generation++
        assertEquals(FillStep.Stopped(FillStop.PAGE_CHANGED), runBlocking { Filler.fill(page, preview) })
        assertEquals(1, page.scripts.size)
    }

    @Test fun aPushStateToAnotherAddressAfterPreviewAlsoStopsTheFill() {
        val page = HostilePage(scanAnswer = scan(checkout))
        val preview = ready(page)
        page.url = "https://shop.example/other" // same origin, history changed without a new page
        assertEquals(FillStep.Stopped(FillStop.PAGE_CHANGED), runBlocking { Filler.fill(page, preview) })
        assertEquals(1, page.scripts.size)
    }

    @Test fun fieldsThatChangeAfterThePreviewAreCheckedOneByOneInThePage() {
        val page = HostilePage(scanAnswer = scan(listOf(f(3, "type" to "email", "name" to "email", "id" to "mail"))), fillAnswer = "0")
        val preview = ready(page)
        assertEquals("input|email|email|mail", preview.items.single().signature)
        // The page swapped the field after the preview: the script finds another signature and fills nothing.
        assertEquals(FillStep.Filled(0), runBlocking { Filler.fill(page, preview) })
        val second = page.scripts.last()
        assertTrue(second.contains("[3, ${FillScripts.jsString("input|email|email|mail")}, ${FillScripts.jsString("asha.rao@example.in")}]"))
        assertTrue(second.contains("signature(el) !== w[1] || !looksFillable(el, doc)"))
    }

    @Test fun aPageThatSaysItChangedDuringTheFillIsReported() {
        val page = HostilePage(scanAnswer = scan(checkout), fillAnswer = "-1")
        assertEquals(FillStep.Stopped(FillStop.PAGE_CHANGED), runBlocking { Filler.fill(page, ready(page)) })
    }

    @Test fun aLyingFillCountIsCappedAtWhatWasSent() {
        val page = HostilePage(scanAnswer = scan(checkout), fillAnswer = "999")
        val preview = ready(page)
        assertEquals(FillStep.Filled(preview.items.size), runBlocking { Filler.fill(page, preview) })
        listOf("\"3\"", "null", "{}", "1e9999", "x").forEach { answer ->
            page.fillAnswer = answer
            assertTrue(runBlocking { Filler.fill(page, preview) } is FillStep.Filled)
        }
    }

    // --- Look-alike labels and hosts ---

    @Test fun lookAlikeLabelsAreShownCleaned_andCannotPoseAsAnotherField() {
        val page = HostilePage(
            scanAnswer = scan(
                listOf(
                    // Direction marks and invisible characters, so the label reads differently from what it is.
                    f(0, "type" to "email", "name" to "x", "label" to "‮liame‬ Your⁦ email⁩﻿"),
                    // Cyrillic "Е" and "а": looks like "Email" but is another word, so no synonym matches it.
                    f(1, "name" to "Еmаil", "label" to "Еmаil"),
                ),
            ),
        )
        val preview = ready(page)
        val item = preview.items.single()
        assertEquals(0, item.index)
        assertEquals("Email", item.detailLabel) // the user's own label leads the row
        assertFalse(item.pageLabel.any { it in "‮‬⁦⁩﻿" })
        assertTrue(item.pageLabel.length <= 60)
    }

    @Test fun theHostInTheQuestionIsTheRealOne_withXnFormForLookAlikes() {
        // "аpple.com" with a Cyrillic "а".
        val page = HostilePage(url = "https://xn--pple-43d.com/login", scanAnswer = scan(checkout, origin = "https://xn--pple-43d.com"))
        assertEquals("xn--pple-43d.com", ready(page).host)
        // A user name part never becomes the shown host.
        val trick = HostilePage(url = "https://shop.example@evil.example/", scanAnswer = scan(checkout, origin = "https://evil.example"))
        assertEquals("evil.example", ready(trick).host)
    }

    // --- Huge and broken answers ---

    @Test fun hugePagesAreCutWhileReading() {
        val many = (0 until 10_000).map { f(it, "type" to "email", "name" to "e$it") }
        val read = FieldScanReader.read(scan(many))
        assertEquals(ScanRead.TooLarge, read) // 10,000 fields is far over the length limit: nothing is parsed

        val hundredAndFifty = (0 until 150).map { "{\"i\":$it,\"tag\":\"input\",\"type\":\"email\"}" }
        val ok = FieldScanReader.read(scan(hundredAndFifty)) as ScanRead.Ok
        assertEquals(FieldScanReader.MAX_FIELDS, ok.scan.fields.size)
    }

    @Test fun anAnswerOverTheLimitIsRefusedBeforeParsing() {
        val page = HostilePage(scanAnswer = "{\"o\":\"https://shop.example\",\"pad\":\"" + "A".repeat(FieldScanReader.MAX_CHARS) + "\"}")
        assertEquals(FillStep.Stopped(FillStop.TOO_LARGE), prepare(page))
        assertEquals(1, page.scripts.size)
    }

    @Test fun longTextAndManyOptionsAreCut() {
        val longLabel = "Email " + "x".repeat(50_000)
        val options = (0 until 500).map { listOf("Option $it", "v$it") }
        val read = FieldScanReader.read(scan(listOf(f(0, "label" to longLabel, "name" to "n".repeat(9_000)), f(1, "tag" to "select", "opt" to options)))) as ScanRead.Ok
        val (text, select) = read.scan.fields
        assertEquals(FieldScanReader.MAX_TEXT, text.label.length)
        assertEquals(FieldScanReader.MAX_TEXT, text.rawName.length)
        assertEquals(FieldScanReader.MAX_OPTIONS, select.options.size)
    }

    @Test fun brokenOrStrangeAnswersBecomeNoFields_neverACrash() {
        val bad = listOf(
            null, "", "null", "undefined", "42", "\"text\"", "[]", "{", "{\"o\":1}", "{\"f\":{}}",
            "{\"o\":\"https://shop.example\",\"o\":\"https://shop.example\"}",
            scan(listOf("{\"i\":\"zero\",\"tag\":\"input\"}")),
            scan(listOf("{\"i\":-1,\"tag\":\"input\"}")),
            scan(listOf("{\"i\":0}")),
            scan(listOf(f(0, "w" to "NaN"))),
            scan(checkout) + " trailing",
            "{\"o\":\"https://shop.example\",\"f\":[" + "[".repeat(5_000) + "]".repeat(5_000) + "]}",
        )
        bad.forEach { answer ->
            val page = HostilePage(scanAnswer = answer)
            val step = prepare(page)
            assertTrue("$answer gave $step", step == FillStep.Stopped(FillStop.NO_FIELDS) || step == FillStep.Stopped(FillStop.PAGE_CHANGED))
            assertEquals(1, page.scripts.size)
        }
    }

    // --- Page text is never code on our side ---

    @Test fun pageTextGoingBackIntoTheSecondScriptIsAlwaysAnEscapedLiteral() {
        val nasty = "e'];alert(1);//\"</script>  \\` \${x}"
        val page = HostilePage(scanAnswer = scan(listOf(f(0, "type" to "email", "name" to nasty, "id" to nasty)), href = "https://shop.example/'+alert(2)+'"))
        val preview = ready(page)
        runBlocking { Filler.fill(page, preview) }
        val second = page.scripts.last()
        assertFalse(second.contains("alert(1)"))
        assertFalse(second.contains("alert(2)"))
        assertFalse(second.contains("</script>"))
        assertFalse(second.contains(' '))
    }

    @Test fun theEscaperOnlyEverWritesSafeCharacters() {
        val samples = listOf("", "plain Text 123", "'\"\\\n\r\t", "  ", "</script><!--", "😀 हिन्दी", "\u0000￿", "\${a}`b`")
        val safe = Regex("""^'([A-Za-z0-9 ]|\\u[0-9a-f]{4})*'$""")
        samples.forEach { s ->
            val literal = FillScripts.jsString(s)
            assertTrue(literal, safe.matches(literal))
            val back = Regex("""\\u([0-9a-f]{4})""").replace(literal.drop(1).dropLast(1)) { it.groupValues[1].toInt(16).toChar().toString() }
            assertEquals(s, back)
        }
    }

    // --- Only after a tap, at ViewModel level ---

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun viewModel(): Pair<BrowserViewModel, FakeAppServices> {
        val repo = FakePersonalDetailsRepository()
        runBlocking { details.forEach { repo.save(it.copy(id = 0)) } }
        val services = FakeAppServices(personalDetails = repo)
        return BrowserViewModel(services) to services
    }

    @Test fun noScriptRunsUntilTheUserTapsFill_andTheSecondOnlyAfterTheSecondTap() {
        val (vm, _) = viewModel()
        val page = HostilePage(scanAnswer = scan(checkout))
        idle()
        assertTrue(page.scripts.isEmpty())
        vm.startFill(page, hasPage = true)
        idle()
        assertEquals(1, page.scripts.size)
        val preview = (vm.fill.value as FillUi.Preview).preview
        assertTrue(preview.items.all { it.ticked })
        vm.setTicked(preview.items.first().index, false)
        vm.confirmFill(page)
        idle()
        assertEquals(2, page.scripts.size)
        assertFalse(page.scripts.last().contains(FillScripts.jsString(preview.items.first().value)))
        assertEquals(FillUi.Idle, vm.fill.value)
        assertEquals(BrowserNotice.Filled(1), vm.notice.value)
    }

    @Test fun aPageChangeDropsTheOpenPreview_andCancelSendsNothing() {
        val (vm, _) = viewModel()
        val page = HostilePage(scanAnswer = scan(checkout))
        vm.startFill(page, hasPage = true)
        idle()
        vm.pageChanged()
        assertEquals(FillUi.Idle, vm.fill.value)
        vm.confirmFill(page)
        idle()
        assertEquals(1, page.scripts.size)

        vm.startFill(page, hasPage = true)
        idle()
        vm.cancelFill()
        vm.confirmFill(page)
        idle()
        assertEquals(2, page.scripts.size) // two scans, never a fill
        assertTrue(page.scripts.all { it == FillScripts.SCAN })
    }

    @Test fun withoutPersonalDetailsNothingRuns() {
        val services = FakeAppServices(personalDetails = FakePersonalDetailsRepository(unreadable = 2))
        val vm = BrowserViewModel(services)
        val page = HostilePage(scanAnswer = scan(checkout))
        vm.startFill(page, hasPage = true)
        idle()
        assertTrue(page.scripts.isEmpty())
        assertEquals(BrowserNotice.NoDetails, vm.notice.value)
    }
}
