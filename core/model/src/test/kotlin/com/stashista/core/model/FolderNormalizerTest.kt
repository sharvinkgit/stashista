package com.stashista.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pins v1.2 `FolderNormalizer` (reference data/FolderNormalizer.kt). */
class FolderNormalizerTest {

    private fun path(expected: String, raw: String?) = assertEquals(expected, FolderNormalizer.normalizePath(raw), "normalizePath($raw)")

    @Test
    fun blankInputGivesEmptyPath() {
        path("", null)
        path("", "")
        path("", "   ")
        path("", "///")
        path("", ">")
        path("", ".")
        path("", "..")
        path("", ". .")
    }

    @Test
    fun dotSegmentsAreDropped() {
        path("A/B", "a/../b")
        path("A/B", "a/./b")
        path("...a", "...a")
    }

    @Test
    fun socialAliasesMoveUnderSocial_d04() {
        path("Social/Instagram", "Insta")
        path("Social/Instagram", "IG")
        path("Social/Instagram", "instagram.com")
        path("Social/Instagram/Reels", "ig/reels")
        path("Social/Instagram/Reels", "Social/insta/reel")
        path("Social/YouTube", "social/youtube")
        path("Social/YouTube", "Social/yt")
        path("Social/YouTube", "youtube")
        path("Social/X", "Twitter")
        path("Social/X", "xcom")
        path("Social/X", "x.com")
        path("Social/X", "twitter.com")
        path("Social/Facebook", "fb")
        path("Social/WhatsApp", "wa")
        path("Social/WhatsApp", "whatsapp")
        path("Social/Telegram", "tg")
        path("Social/Snapchat", "snap")
        path("Social/TikTok", "TIKTOK")
        path("Social/LinkedIn", "linkedin")
        path("Social/Pinterest/Users", "Pinterest/Users")
        path("Social/Instagram/X", "Instagram/X")
    }

    @Test
    fun rootAliases_d04() {
        path("Websites", "web")
        path("Websites", "sites")
        path("Websites", "website")
        path("Websites/example.com", "Websites/Example.COM")
        path("Shopping", "shop")
        path("Shopping/Products", "shops/products")
        path("Shopping/Products", "shopping/product")
        path("Shopping/Products", "products")
        path("Shopping/Products/Shoes", "product/shoes")
        path("Social", "socials")
        path("Social", "social media")
        path("Social", "Social")
        path("Reels", "reel")
        path("Websites/Insta", "Web/insta") // social aliases apply only at the root and under Social
        path("A/Instagram", "a/instagram") // exact app spelling applies deeper
        path("Shopping/YouTube", "Shopping/youtube")
    }

    @Test
    fun titleCaseAndCleaning_d03() {
        path("My Cool Folder", "my cool folder")
        path("ELECTRONICS", "ELECTRONICS") // only a lower case first letter is changed
        path("IPhone Cases", "iPhone cases")
        path("Shoes/Running", "shoes/running")
        path("My Folder", "my   folder")
        path("Myfolder", "my:fol*der?")
        path("Ab", "a|b")
        path("A/B", "a\\b")
        path("A/B", "a>b")
        path("A/B", "a//b")
        path("A/B", " a / b ")
        path("Ab", "a\tb")
        path("Ab", "a\u0000b")
        path("Café", "café")
        path("名前", "名前")
        path("Others", "others")
        path("!!!", "!!!")
        path("example.com", "Example.com")
        path("Not A.domain", "not a.domain")
    }

    @Test
    fun hiddenCharactersAreStrippedAndIndicJoinersStay() {
        path("Shoes", "Sh\u200Boes\uFEFF")
        path("Shoes", "\u202Eshoes\u2066\u200E\u00AD\u0085")
        path("Shoes", "sh\u200Does\u200C")
        path("Social/Instagram", "In\u200Bsta")
        path("", "\u200B/\u200D")
        path("", ".\u200B.")
        path("A B", "a\u2028b")
        path("\u0915\u094D\u200D\u0937", "\u0915\u094D\u200D\u0937") // half form
        path("\u0930\u094D\u200D\u092F", "\u0930\u094D\u200D\u092F") // Marathi eyelash ra
        path("\u0915\u094D\u200C\u0937", "\u0915\u094D\u200C\u0937")
        path("\uD83D\uDC68\u200D\uD83D\uDC69", "\uD83D\uDC68\u200D\uD83D\uDC69") // emoji family
        assertEquals("Ab", FolderNormalizer.normalizeSegment("a\u200Bb"))
        val cut = FolderNormalizer.normalizePath("a".repeat(37) + "\u0915\u094D\u200D\u0937")
        assertEquals(cut, FolderNormalizer.normalizePath(cut))
    }

    @Test
    fun depthAndLengthLimits_d03() {
        path("A/B/C/D/E", "a/b/c/d/e/f")
        path("Social/Instagram/A/B/C", "instagram/a/b/c/d") // the Social prefix counts: the last level is lost (FIX-19 is about telling the user)
        val long = FolderNormalizer.normalizePath("a".repeat(50))
        assertEquals(40, long.length)
        assertEquals("A" + "a".repeat(39), long)
        assertEquals(5, FolderNormalizer.MAX_DEPTH)
        assertEquals(40, FolderNormalizer.MAX_SEGMENT_LENGTH)
    }

    @Test
    fun normalizingTwiceChangesNothing_d03() {
        listOf(
            "Insta", "ig/reels", "a/b/c/d/e/f", "instagram/a/b/c/d", "product/shoes", "my cool folder", "a".repeat(60), "a b ".repeat(20),
            "Social/yt/Channels", "web/Example.COM", "x", "Reels", "!!!", "...a", "A\\B>C", "social media/ig", "Shopping/Social",
        ).forEach {
            val once = FolderNormalizer.normalizePath(it)
            assertEquals(once, FolderNormalizer.normalizePath(once), it)
        }
    }

    @Test
    fun normalizeSegment() {
        assertEquals("Instagram", FolderNormalizer.normalizeSegment("insta"))
        assertEquals("A B", FolderNormalizer.normalizeSegment("a/b"))
        assertEquals("Shopping", FolderNormalizer.normalizeSegment("Shop"))
        assertEquals("Reels", FolderNormalizer.normalizeSegment("reel"))
        assertEquals("X", FolderNormalizer.normalizeSegment("x.com"))
        assertEquals("Websites", FolderNormalizer.normalizeSegment("web"))
        assertEquals("Myname", FolderNormalizer.normalizeSegment("my:name"))
        assertEquals("", FolderNormalizer.normalizeSegment("  "))
        assertEquals("", FolderNormalizer.normalizeSegment(".."))
        assertEquals(40, FolderNormalizer.normalizeSegment("a".repeat(50)).length)
    }

    @Test
    fun pathHelpers() {
        assertEquals("A/B", FolderNormalizer.parentOf("A/B/C"))
        assertNull(FolderNormalizer.parentOf("A"))
        assertNull(FolderNormalizer.parentOf("A/"))
        assertNull(FolderNormalizer.parentOf("/A"))
        assertEquals("C", FolderNormalizer.nameOf("A/B/C"))
        assertEquals("A", FolderNormalizer.nameOf("A/"))
        assertEquals("A", FolderNormalizer.nameOf("A"))
        assertEquals(listOf("A", "A/B", "A/B/C"), FolderNormalizer.ancestorsAndSelf("A/B/C"))
        assertEquals(listOf("A", "A/B"), FolderNormalizer.ancestorsAndSelf(" A / B "))
        assertEquals(listOf("A", "A/B"), FolderNormalizer.ancestorsAndSelf("A//B"))
        assertEquals(emptyList(), FolderNormalizer.ancestorsAndSelf(""))
        assertTrue(FolderNormalizer.isSameOrDescendant("A/B", "a"))
        assertTrue(FolderNormalizer.isSameOrDescendant("A", "A"))
        assertTrue(FolderNormalizer.isSameOrDescendant("a/b/c", "A/B"))
        assertFalse(FolderNormalizer.isSameOrDescendant("AB", "A"))
        assertFalse(FolderNormalizer.isSameOrDescendant("A/Bx", "A/B"))
    }

    @Test
    fun socialAppNamesAndCategoryDefaults() {
        assertEquals("Instagram", FolderNormalizer.canonicalSocialApp("ig"))
        assertEquals("X", FolderNormalizer.canonicalSocialApp("Twitter"))
        assertNull(FolderNormalizer.canonicalSocialApp(null))
        assertNull(FolderNormalizer.canonicalSocialApp("foo"))
        assertNull(FolderNormalizer.canonicalSocialApp("social"))
        assertEquals("Shopping/Products", FolderNormalizer.categoryDefault(LinkCategory.PRODUCT, null))
        assertEquals("Social/Instagram", FolderNormalizer.categoryDefault(LinkCategory.SOCIAL, "ig"))
        assertEquals("Social", FolderNormalizer.categoryDefault(LinkCategory.SOCIAL, null))
        assertEquals("Social", FolderNormalizer.categoryDefault(LinkCategory.SOCIAL, "Foo"))
        assertEquals("Websites", FolderNormalizer.categoryDefault(LinkCategory.WEBSITE, "Instagram"))
    }

    @Test
    fun defaultFolders_d01() {
        val all = FolderNormalizer.DEFAULT_FOLDERS
        assertEquals(24, all.size) // Social + 13 apps + Reels + 6 creator folders + Shopping, Products, Websites
        assertEquals(listOf("Social", "Social/Instagram", "Social/Instagram/Reels", "Social/Instagram/Users"), all.take(4))
        assertTrue("Social/YouTube/Channels" in all)
        assertFalse("Social/YouTube/Users" in all)
        assertEquals(listOf("Shopping", "Shopping/Products", "Websites"), all.takeLast(3))
        listOf("Social", "social/instagram", "Social/Instagram/Reels", "Social/Instagram/Users", "Social/YouTube/Channels", "Social/X/Users",
            "Shopping/", " Websites ", "Shopping/Products").forEach { assertTrue(FolderNormalizer.isDefaultFolder(it), it) }
        listOf("Social/YouTube/Users", "Social/Reddit/Users", "Websites/example.com", "", "  ").forEach { assertFalse(FolderNormalizer.isDefaultFolder(it), it) }
        assertFalse(FolderNormalizer.isDefaultFolder(null))
        assertEquals("Social/Instagram/Reels", FolderNormalizer.INSTAGRAM_REELS)
        assertEquals("Shopping/Products", FolderNormalizer.SHOPPING_PRODUCTS)
    }

    @Test
    fun genericNames_d05() {
        listOf("Others", "other", "MISC", "Miscellaneous", "general", "Uncategorized", "Uncategorised", "unsorted", "untitled", "Others!", "Misc.")
            .forEach { assertTrue(FolderNormalizer.isGenericFolderName(it), it) }
        listOf("Other things", "Shoes", "", "  ").forEach { assertFalse(FolderNormalizer.isGenericFolderName(it), it) }
        assertFalse(FolderNormalizer.isGenericFolderName(null))
    }
}
