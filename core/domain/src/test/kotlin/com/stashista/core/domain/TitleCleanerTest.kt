package com.stashista.core.domain

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** PARITY C07 (titles) and C08 (descriptions). */
class TitleCleanerTest {

    private fun title(raw: String?, domain: String = "example.com") = TitleCleaner.shortTitle(raw, domain)

    @Test
    fun siteNamesAreRemovedFromEitherEnd() {
        assertEquals("Blue Mug", title("Blue Mug | Example", "example.com"))
        assertEquals("Blue Mug", title("Example - Blue Mug", "example.com"))
        assertEquals("Blue Mug", title("Blue Mug – YouTube", "example.com"))
        assertEquals("Blue Mug", title("Blue Mug: example.com", "other.org"))
    }

    @Test
    fun junkAndBlankTitlesFallBackToTheDomain() {
        assertEquals("example.com", title("Instagram"))
        assertEquals("example.com", title("Just a moment..."))
        assertEquals("example.com", title("   "))
        assertEquals("example.com", title(null))
        assertEquals("Untitled link", title(null, ""))
    }

    @Test
    fun notificationCountsAreDropped() = assertEquals("Inbox news", title("(3) Inbox news"))

    @Test
    fun shopPhrasesAreRemoved() {
        assertEquals("Roadster Men Black Shirt", title("Buy Roadster Men Black Shirt online at best prices", "myntra.com"))
        assertEquals("Echo Dot", title("Amazon.in: Echo Dot", "amazon.in"))
        assertEquals("Galaxy S24", title("Galaxy S24 price in India - Shop Online", "samsung.com"))
    }

    @Test
    fun shopTitlesKeepOnlyTheNamePart() =
        assertEquals("Roadster Men Black Shirt", title("Buy Roadster Men Black Shirt - Shirts for Men 123", "myntra.com"))

    @Test
    fun socialCaptionsBecomeTheTitle() {
        assertEquals(
            "Best sunrise ever",
            title("Asha (@asha) on Instagram: \"Best sunrise ever #sunrise 🌅\"", "instagram.com"),
        )
        assertEquals("Asha – Instagram", title("Asha (@asha) • Instagram photos and videos", "instagram.com"))
        assertEquals("Asha – Instagram", title("Instagram photo by Asha • May 1", "instagram.com"))
    }

    @Test
    fun atMostEightWordsAndEightyCharacters() {
        assertEquals("one two three four five six seven eight", title("one two three four five six seven eight nine ten"))
        val long = "a".repeat(30) + " " + "b".repeat(30) + " " + "c".repeat(30)
        assertTrue(title(long).length <= 80)
    }

    @Test
    fun hiddenAndDirectionCharactersNeverSurvive() {
        val out = title("Safe‮ gnp.exe‏\u0007 title")
        assertFalse(out.any { it == '‮' || it == '‏' || it == '\u0007' })
    }

    @Test
    fun descriptionsAreCutAtTwentyWords() {
        val words = (1..30).joinToString(" ") { "w$it" }
        assertEquals((1..20).joinToString(" ") { "w$it" } + "…", TitleCleaner.shortDescription(words))
        assertEquals("short text", TitleCleaner.shortDescription("  short   text "))
        assertEquals("", TitleCleaner.shortDescription(null))
    }

    @Test
    fun descriptionsWithoutSpacesAreCutAt200Characters() {
        val cjk = "漢".repeat(300)
        assertEquals("漢".repeat(200) + "…", TitleCleaner.shortDescription(cjk))
    }

    @Test
    fun instagramDescriptionsGiveTheirCaption() =
        assertEquals("Lovely day out", TitleCleaner.shortDescription("1,234 likes, 56 comments - asha on May 1, 2024: \"Lovely day out\""))
}
