package com.stashista.core.model.shelf

import kotlin.test.Test
import kotlin.test.assertEquals

/** Design section 6. */
class WordSearchTest {
    @Test
    fun wordsMatchFromTheirStartInAnyOrder() {
        listOf(
            Triple("saree", "Silk Sarees", true),
            Triple("sarees", "Silk saree", true),
            Triple("sar sil", "Silk saree", true),
            Triple("silk cotton", "Silk saree", false),
            Triple("lamp", "Glamp tent", false),
            Triple("lamp", "Glamp desk-lamp", true),
            Triple("साड़ी", "बनारसी साड़ी", true),
            Triple("नारसी", "बनारसी साड़ी", false),
            Triple("पुरण", "पुरणपोळी रेसिपी", true),
            Triple("ळी", "पुरणपोळी", false), // the sign before it does not start a new word
            Triple("", "anything", true),
        ).forEach { (query, text, found) -> assertEquals(found, WordSearch.of(query)(listOf(text)), "$query in $text") }
    }
}
