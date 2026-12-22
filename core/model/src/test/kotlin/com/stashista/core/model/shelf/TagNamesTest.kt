package com.stashista.core.model.shelf

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkTag
import com.stashista.core.model.TagSource
import org.junit.Test
import kotlin.test.assertEquals

class TagNamesTest {
    private fun link(main: String, vararg tags: String, category: LinkCategory = LinkCategory.WEBSITE, url: String = "https://example.com") =
        LinkItem(
            url = url, canonicalKey = url, title = "t", domain = "example.com", category = category, folderPath = main,
            tags = tags.map { LinkTag(it, TagSource.USER, 0) }, socialApp = "Instagram", createdAt = 0, updatedAt = 0,
        )

    @Test
    fun names() {
        listOf(
            link("Websites/example.com", "Websites/Recipes", "Social/Instagram/Reels/Food", "Websites/food") to listOf("Recipes", "food"),
            link("Social/Instagram/Reels", "Social", "Social/Instagram/Users", "Shopping/Products", "Maps") to emptyList(),
            link("Ideas", "Social/Instagram/Food", "Maps/Temples") to listOf("Food", "Temples", "Ideas"),
        ).forEach { (link, expected) -> assertEquals(expected, TagNames.of(link), link.folderPath) }
    }

    @Test
    fun paths() {
        val folders = listOf("Websites/a.com/Food", "Websites/Food", "Shopping/Products/Gifts/Food", "Social/Instagram/Reels/Food")
        val social = LinkCategory.SOCIAL
        listOf(
            link("Websites") to "Websites/Food",
            link("Shopping/Products", category = LinkCategory.PRODUCT) to "Shopping/Products/Gifts/Food",
            link("Social/Instagram", category = social) to "Social/Instagram/Food",
            link("Social/Instagram", category = social, url = "https://instagram.com/reel/x") to "Social/Instagram/Reels/Food",
        ).forEach { (link, expected) -> assertEquals(expected, TagNames.pathFor(link, "food", folders), link.folderPath) }
    }
}
