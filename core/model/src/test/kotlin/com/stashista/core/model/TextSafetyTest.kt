package com.stashista.core.model

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** SECURITY_PLAN 2.1: titles, names and descriptions from outside lose hidden characters before they are shown or stored. */
class TextSafetyTest {

    private val hidden = "‪‫‬‭‮⁦⁧⁨⁩‎‏﻿؜"

    @Test
    fun controlCharactersAreRemoved() {
        assertEquals("abc", TextSafety.clean("a\u0000b\u0007c\u007F\u009B", 100))
        assertEquals("line1 line2 x", TextSafety.clean("line1\nline2\tx", 100))
        assertEquals("a b c", TextSafety.clean("a\r\nb c", 100).replace("  ", " "))
        assertEquals("", TextSafety.clean(null, 100))
        assertEquals("", TextSafety.clean("  \n ", 100))
    }

    @Test
    fun directionCharactersAreRemoved() {
        // "invoice‮fdp.exe" would be shown as "invoiceexe.pdf"
        assertEquals("invoicefdp.exe", TextSafety.clean("invoice‮fdp.exe", 100))
        hidden.forEach { assertEquals("ab", TextSafety.clean("a${it}b", 100), "U+%04X".format(it.code)) }
    }

    @Test
    fun joinersStayForIndianScriptsAndEmoji() {
        val family = "👨‍👩‍👧"
        assertEquals(family, TextSafety.clean(family, 100))
        val kssa = "क्‍ष" // half form needs ZWJ
        assertEquals(kssa, TextSafety.clean(kssa, 100))
        val persian = "می‌خواهم"
        assertEquals(persian, TextSafety.clean(persian, 100))
        listOf("नमस्ते", "தமிழ்", "తెలుగు", "ಕನ್ನಡ", "മലയാളം", "বাংলা", "ગુજરાતી", "ਪੰਜਾਬੀ", "ଓଡ଼ିଆ").forEach {
            assertEquals(java.text.Normalizer.normalize(it, java.text.Normalizer.Form.NFC), TextSafety.clean(it, 100))
        }
    }

    @Test
    fun textIsNormalisedToNfc() {
        assertEquals("é", TextSafety.clean("é", 100))
        assertEquals("Amélie".length - 1, TextSafety.clean("Amélie", 100).length)
    }

    @Test
    fun cutByCodePointNeverSplitsASurrogatePair() {
        assertEquals("😀😀", TextSafety.clean("😀😀😀", 2))
        assertEquals("a", TextSafety.clean("a😀", 1))
        assertEquals("ab", TextSafety.clean("abc", 2))
        assertEquals("", TextSafety.clean("abc", 0))
        assertEquals("👨", TextSafety.clean("👨‍👩", 2)) // no dangling joiner at the end
    }

    @Test
    fun hugeInputIsCutWhileReading() {
        val huge = "x‮".repeat(5_000_000)
        val start = System.nanoTime()
        val out = TextSafety.clean(huge, 200)
        assertEquals("x".repeat(200), out)
        assertTrue(System.nanoTime() - start < 1_000_000_000L, "should stop reading early")
    }

    @Test
    fun fuzzOutputIsCleanShortAndStable() {
        val random = Random(42)
        val pieces = listOf("a", "é", "é", "😀", "\uD83D", "\uDE00", "‍", "‌", "‮", "\u0000", "\n", " ", "क्", "﻿", "⁧", "ा")
        repeat(3_000) {
            val text = buildString { repeat(random.nextInt(0, 40)) { append(pieces[random.nextInt(pieces.size)]) } }
            val max = random.nextInt(0, 30)
            val out = TextSafety.clean(text, max)
            assertTrue(out.codePointCount(0, out.length) <= max, "too long: $out")
            assertTrue(out.none { it.isISOControl() || it in hidden }, "hidden character left in $out")
            assertEquals(out, TextSafety.clean(out, max), "cleaning twice changes nothing")
        }
    }
}
