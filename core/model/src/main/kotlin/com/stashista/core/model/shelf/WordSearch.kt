package com.stashista.core.model.shelf

import java.text.Normalizer

object WordSearch {
    // Marks (Hindi and Marathi vowel signs) and the joiners are parts of a word.
    private val BETWEEN = Regex("""[^\p{L}\p{M}\p{N}\u200C\u200D]+""")

    /** Words match from their start, in any order, and all are needed; "sarees" finds "saree". */
    fun of(query: String): (List<String>) -> Boolean {
        // Searching without the "s" also finds the word with it.
        val words = composed(query).split(BETWEEN).filter { it.isNotEmpty() }
            .map { if (it.length > 3 && it.endsWith('s', ignoreCase = true)) it.dropLast(1) else it }
        return { texts ->
            val same = texts.map(::composed)
            words.all { word -> same.any { startsAWord(it, word) } }
        }
    }

    // Hindi ड़ can arrive as one code point or as ड plus a dot; this makes both the same.
    private fun composed(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)

    private fun startsAWord(text: String, word: String): Boolean {
        var at = text.indexOf(word, ignoreCase = true)
        while (at >= 0) {
            if (at == 0 || !inWord(text.codePointBefore(at))) return true
            at = text.indexOf(word, at + 1, ignoreCase = true)
        }
        return false
    }

    internal fun inWord(c: Int): Boolean = Character.isLetterOrDigit(c) || c == 0x200C || c == 0x200D ||
        Character.getType(c).toByte().let {
            it == Character.NON_SPACING_MARK || it == Character.COMBINING_SPACING_MARK || it == Character.ENCLOSING_MARK
        }
}
