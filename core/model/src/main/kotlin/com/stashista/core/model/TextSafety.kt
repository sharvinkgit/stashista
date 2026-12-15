package com.stashista.core.model

import java.text.Normalizer

/**
 * Cleans text from outside (titles, names, descriptions, AI answers) before it is shown or stored (SECURITY_PLAN 2.1).
 * Removes control characters, direction-changing characters (U+202A–202E, U+2066–2069, U+200E/F, U+061C), U+FEFF and
 * broken surrogates; line breaks and tabs become spaces. Keeps U+200C and U+200D: Indian languages and emoji need them.
 * Normalises to NFC, then cuts by code point, so an emoji is never split in half.
 */
object TextSafety {

    /** Read at most this many kept code points past `max`, so a huge input is cut while reading. */
    private const val SLACK = 64

    fun clean(text: String?, max: Int): String {
        require(max >= 0)
        if (text.isNullOrEmpty() || max == 0) return ""
        val kept = StringBuilder(minOf(text.length, max + SLACK))
        var count = 0
        var i = 0
        while (i < text.length && count < max + SLACK) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            when {
                isLineBreakOrTab(cp) -> kept.append(' ')
                isHidden(cp) -> continue
                else -> kept.appendCodePoint(cp)
            }
            count++
        }
        val normal = Normalizer.normalize(kept, Normalizer.Form.NFC).trim()
        val end = if (normal.codePointCount(0, normal.length) > max) normal.offsetByCodePoints(0, max) else normal.length
        return normal.substring(0, end).trimEnd { it.isWhitespace() || it == '‌' || it == '‍' }
    }

    private fun isLineBreakOrTab(cp: Int) = cp in 0x09..0x0D || cp == 0x85 || cp == 0x2028 || cp == 0x2029

    private fun isHidden(cp: Int): Boolean =
        Character.getType(cp) == Character.CONTROL.toInt() ||
            Character.getType(cp) == Character.SURROGATE.toInt() || // only a broken pair gets here
            cp in 0x202A..0x202E || cp in 0x2066..0x2069 || cp == 0x200E || cp == 0x200F || cp == 0x061C || cp == 0xFEFF
}
