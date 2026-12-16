package com.stashista.core.domain

import com.stashista.core.domain.FolderSimilarity.Verdict
import com.stashista.core.model.LinkCategory
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PARITY J04, J05, J07: similar folders are reused, unsure ones are listed. */
class FolderSimilarityTest {

    private fun verdict(a: String, b: String) = FolderSimilarity.compareNames(a, b)

    @Test
    fun singularAndPluralAndSpacingAreTheSame() {
        assertEquals(Verdict.SAME, verdict("Recipes", "recipe"))
        assertEquals(Verdict.SAME, verdict("Make up", "Makeup"))
        assertEquals(Verdict.SAME, verdict("Accessories", "Accessory"))
        assertEquals(Verdict.SAME, verdict("Tips & Tricks", "Tricks and Tips"))
    }

    @Test
    fun singularRules() {
        assertEquals("recipe", FolderSimilarity.singular("recipes"))
        assertEquals("accessory", FolderSimilarity.singular("accessories"))
        assertEquals("dress", FolderSimilarity.singular("dress"))
        assertEquals("box", FolderSimilarity.singular("boxes"))
        assertEquals("gas", FolderSimilarity.singular("gas"))
    }

    @Test
    fun wordGroupsAreSimilar() {
        assertEquals(Verdict.SIMILAR, verdict("Clothing", "Fashion"))
        assertEquals(Verdict.SIMILAR, verdict("Artificial Intelligence", "AI"))
        assertEquals(Verdict.SIMILAR, verdict("Home Decor", "Interior"))
        assertEquals(Verdict.SIMILAR, verdict("Gym", "Workout"))
    }

    @Test
    fun wordOverlapOfSixTenthsIsSimilar() {
        // 3 shared words out of 5 different words = 0.6
        assertEquals(Verdict.SIMILAR, verdict("Alpha Beta Gamma Delta", "Alpha Beta Gamma Epsilon"))
        // 2 of 4 = 0.5: only unsure
        assertEquals(Verdict.UNSURE, verdict("Alpha Beta Gamma", "Alpha Beta Delta"))
    }

    @Test
    fun partialOverlapContainmentAndOneLetterAreUnsure() {
        assertEquals(Verdict.UNSURE, verdict("Tech", "Tech News"))
        assertEquals(Verdict.UNSURE, verdict("Shirts", "Skirts"))
        assertEquals(Verdict.UNSURE, verdict("Photograph", "Photographers")) // one name inside the other
    }

    @Test
    fun unrelatedAndEmptyNamesAreDifferent() {
        assertEquals(Verdict.DIFFERENT, verdict("Recipes", "Fitness"))
        assertEquals(Verdict.DIFFERENT, verdict("The", "Recipes"))
        assertEquals(Verdict.DIFFERENT, verdict("", "Recipes"))
        assertEquals(Verdict.DIFFERENT, verdict("Cat", "Car")) // short words never count as a typo
    }

    @Test
    fun scopeOfSocialPathsIsTheApp() {
        assertEquals("Social/YouTube", FolderSimilarity.scopeOf("Social/YouTube/Music"))
        assertEquals("Social/Instagram/Reels", FolderSimilarity.scopeOf("Social/Instagram/Reels/Fitness"))
        assertEquals("Websites", FolderSimilarity.scopeOf("Websites/Recipes"))
        assertEquals("Shopping", FolderSimilarity.scopeOf("Shopping/Products/Shoes"))
    }

    @Test
    fun matchReusesTheSameFolderInTheSameScopeOnly() {
        val existing = listOf("Websites", "Websites/Recipes", "Shopping/Products/Recipes", "Social/YouTube/Recipes")
        assertEquals("Websites/Recipes", FolderSimilarity.match("Websites/recipe", existing).reuse)
        assertEquals("Websites/Recipes", FolderSimilarity.match("websites/recipes", existing).reuse) // exact, any case
        assertEquals("Social/YouTube/Recipes", FolderSimilarity.match("Social/YouTube/Food", existing).reuse)
        assertNull(FolderSimilarity.match("Social/Instagram/Recipes", existing).reuse)
    }

    @Test
    fun matchPrefersSameNameThenSameParentThenShallower() {
        val existing = listOf("Websites/Clothing", "Websites/Fashion", "Websites/Style/Fashion")
        assertEquals("Websites/Fashion", FolderSimilarity.match("Websites/Fashion Tips Daily/Fashion", existing).reuse)
        assertEquals("Websites/Clothing", FolderSimilarity.match("Websites/Apparel", existing).reuse) // shallower, then A-Z
    }

    @Test
    fun matchListsUnsureFoldersAndNeverTheBareRootOrOwnAncestry() {
        val existing = listOf("Websites", "Websites/Tech News", "Websites/Tech")
        val match = FolderSimilarity.match("Websites/Tech Reviews", existing)
        assertNull(match.reuse)
        assertEquals(listOf("Websites/Tech", "Websites/Tech News"), match.unsure.sorted())
        // a folder of the candidate's own ancestry is not the same topic
        assertNull(FolderSimilarity.match("Websites/Tech/Tech", listOf("Websites/Tech")).reuse)
        assertTrue(FolderSimilarity.match("Websites/Cooking", listOf("Websites")).unsure.isEmpty())
    }

    @Test
    fun unsureListHasAtMostFive() {
        val existing = (1..8).map { "Websites/Tech $it Zeta" }
        assertEquals(5, FolderSimilarity.match("Websites/Tech", existing).unsure.size)
    }

    @Test
    fun tokensDropStopWordsAndSymbols() {
        assertEquals(listOf("tip", "trick"), FolderSimilarity.tokens("The Tips & Tricks"))
        assertTrue(FolderSimilarity.tokens("   ").isEmpty())
        assertEquals(listOf("lunch"), FolderSimilarity.tokens("my lunch"))
        assertNull(FolderSimilarity.match("", emptyList()).reuse)
        assertEquals(LinkCategory.WEBSITE, LinkCategory.WEBSITE)
    }
}
