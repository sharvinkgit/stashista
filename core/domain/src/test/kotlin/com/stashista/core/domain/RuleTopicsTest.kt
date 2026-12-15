package com.stashista.core.domain

import com.stashista.core.model.LinkCategory
import org.junit.Test
import kotlin.test.assertEquals

/** PARITY J07: rule topics without AI. */
class RuleTopicsTest {
    private fun topics(category: LinkCategory, title: String, description: String = "", app: String? = null, reel: Boolean = false) =
        FolderSimilarity.ruleTopics(category, app, reel, title, description)

    @Test
    fun websiteTopicGoesUnderWebsites() {
        assertEquals(listOf("Websites/Recipes"), topics(LinkCategory.WEBSITE, "Easy pasta recipe"))
    }

    @Test
    fun atMostTwoTopicsBestMatchFirst() {
        val found = topics(LinkCategory.WEBSITE, "Kotlin coding tutorial for beginners with python and a guitar song")
        assertEquals(2, found.size)
        assertEquals("Websites/Programming", found.first())
    }

    @Test
    fun productsGetShoesButOtherPlacesDoNot() {
        assertEquals(listOf("Shopping/Products/Shoes"), topics(LinkCategory.PRODUCT, "Running sneaker"))
        assertEquals(emptyList(), topics(LinkCategory.WEBSITE, "Running sneaker"))
    }

    @Test
    fun socialTopicsStayInTheApp() {
        assertEquals(listOf("Social/Instagram/Reels/Fitness"), topics(LinkCategory.SOCIAL, "abs workout", app = "Instagram", reel = true))
        assertEquals(listOf("Social/YouTube/Music"), topics(LinkCategory.SOCIAL, "new album", app = "YouTube"))
        assertEquals(emptyList(), topics(LinkCategory.SOCIAL, "new album", app = null))
    }

    @Test
    fun noKeywordNoTopic() {
        assertEquals(emptyList(), topics(LinkCategory.WEBSITE, "Quarterly report"))
        assertEquals(emptyList(), topics(LinkCategory.WEBSITE, ""))
    }

    @Test
    fun descriptionCounts() {
        assertEquals(listOf("Websites/Travel"), topics(LinkCategory.WEBSITE, "My notes", "best hotel and flight deals"))
    }
}
