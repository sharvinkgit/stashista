package com.stashista.core.model

import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** SECURITY_PLAN 6.3: the phone log gets fixed text and an error class name, never a URL, key or exception text. */
/** Built from parts so the repository secret scan never sees a key-shaped text. */
private val FAKE_GROQ_KEY = "gsk" + "_" + "ABCDEFGHIJKLMNOPQRSTUVWXYZ012345"

class SafeLogTest {

    private data class Line(val level: SafeLog.Level, val tag: String, val message: String, val errorClass: String?)

    private val lines = mutableListOf<Line>()

    private fun record() {
        SafeLog.sink = SafeLog.Sink { level, tag, message, errorClass -> lines += Line(level, tag, message, errorClass) }
    }

    @AfterTest
    fun restore() {
        SafeLog.sink = SafeLog.Sink.NONE
    }

    @Test
    fun defaultSinkWritesNothing() {
        assertEquals(SafeLog.Sink.NONE, SafeLog.sink)
        SafeLog.e("Fetch", "Page read failed", IOException("https://secret.example/?key=gsk_123"))
    }

    @Test
    fun onlyTheErrorClassNameIsPassedOn() {
        record()
        SafeLog.e("Fetch", "Page read failed", IOException("timeout for https://private.example/path?token=abc"))
        assertEquals(listOf(Line(SafeLog.Level.ERROR, "Fetch", "Page read failed", "java.io.IOException")), lines)
    }

    @Test
    fun urlsHostsMailAndKeysInTheTextAreRemoved() {
        record()
        SafeLog.w("Ai", "Key " + FAKE_GROQ_KEY + " refused for https://x.example/a and shop.example")
        SafeLog.i("Profiles", "sent to someone@example.com, token=abc123")
        val all = lines.joinToString { it.message }
        listOf("gsk_", "x.example", "https", "shop.example", "someone", "example.com", "abc123").forEach {
            assertFalse(all.contains(it), "$it leaked: $all")
        }
        assertTrue(lines[0].message.startsWith("Key "), lines[0].message)
        assertTrue(lines[0].message.contains("refused for"), lines[0].message)
    }

    @Test
    fun oneLineAndShort() {
        record()
        SafeLog.d("T\nag", "first\nFAKE second line‮", null)
        SafeLog.i("Tag", "word ".repeat(200))
        assertEquals("first FAKE second line", lines[0].message)
        assertEquals("T ag", lines[0].tag)
        assertTrue(lines[1].message.length <= SafeLog.MAX_MESSAGE, "${lines[1].message.length}")
    }

    @Test
    fun aFailingSinkDoesNotCrashTheCaller() {
        SafeLog.sink = SafeLog.Sink { _, _, _, _ -> throw IllegalStateException("sink broke") }
        SafeLog.e("Tag", "still fine", RuntimeException())
    }
}
