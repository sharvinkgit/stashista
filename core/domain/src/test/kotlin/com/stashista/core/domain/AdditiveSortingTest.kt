package com.stashista.core.domain

import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.TagSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** PARITY J03, J05, J06: suggested folders are added as tags, never moved, never wrong for the link's type. */
class AdditiveSortingTest {
    private val env = SortEnv()
    private val tagger = FolderTagger(env.links, env.folders)

    private suspend fun tag(id: Long, vararg paths: String, source: TagSource = TagSource.RULE): FolderTagger.Result {
        val known = env.folders.paths().toCollection(LinkedHashSet())
        return tagger.addTags(env.row(id), paths.toList(), known, source)
    }

    @Test
    fun addsAtMostTwoTagsAndKeepsTheMainFolder() = runTest {
        val id = env.add("https://a.example/1", folder = "Websites/a.example")
        val result = tag(id, "Websites/Recipes", "Websites/Travel", "Websites/Music")
        val link = env.row(id)
        assertEquals(listOf("Websites/Recipes", "Websites/Travel"), result.added)
        assertEquals(2, result.created)
        assertEquals("Websites/a.example", link.folderPath)
        assertEquals(result.added, env.tags(link))
        assertTrue(link.tags.all { it.source == TagSource.RULE })
        assertTrue(!link.userSorted)
    }

    @Test
    fun existingTagsAndUserFoldersStay() = runTest {
        val id = env.add("https://a.example/1", folder = "My Stuff") { it.copy(userSorted = true) }
        env.links.addTag(listOf(id), "Websites/Mine", TagSource.USER)
        tag(id, "Websites/Recipes")
        val link = env.row(id)
        assertEquals("My Stuff", link.folderPath)
        assertEquals(listOf("Websites/Mine", "Websites/Recipes"), env.tags(link))
    }

    @Test
    fun skipsFoldersTheLinkIsAlreadyInOrBelow() = runTest {
        val id = env.add("https://a.example/1", folder = "Websites/Recipes/Cakes")
        val result = tag(id, "Websites/Recipes", "Websites/Recipes/Cakes", "Websites/Travel")
        assertEquals(listOf("Websites/Travel"), result.added)
    }

    @Test
    fun reusesASimilarFolderInsteadOfCreatingOne() = runTest {
        env.folders.ensure("Websites/Recipes", FolderOrigin.USER)
        val id = env.add("https://a.example/1")
        val result = tag(id, "Websites/Recipe")
        assertEquals(listOf("Websites/Recipes"), result.added)
        assertEquals(0, result.created)
        assertEquals(1, env.folders.paths().count { it.startsWith("Websites/Rec", ignoreCase = true) })
    }

    @Test
    fun anUnsureMatchReusesForAiAndCreatesForRules() = runTest {
        env.folders.ensure("Websites/Tech News", FolderOrigin.USER)
        val ai = env.add("https://a.example/1")
        val rules = env.add("https://a.example/2")
        assertEquals(listOf("Websites/Tech News"), tag(ai, "Websites/Tech", source = TagSource.AI).added)
        assertEquals(listOf("Websites/Tech"), tag(rules, "Websites/Tech", source = TagSource.RULE).added)
    }

    @Test
    fun newFoldersAreAutoAndOldOnesKeepTheirOrigin() = runTest {
        env.folders.ensure("Websites/Recipes", FolderOrigin.USER)
        val id = env.add("https://a.example/1")
        tag(id, "Websites/Recipes", "Websites/Travel")
        val origins = env.folders.observeAll().first().associate { it.path to it.origin }
        assertEquals(FolderOrigin.USER, origins["Websites/Recipes"])
        assertEquals(FolderOrigin.AUTO, origins["Websites/Travel"])
    }

    @Test
    fun foldersOfTheWrongTypeAreRefused() = runTest {
        val product = env.add("https://shop.example/p", folder = "Shopping/Products", category = LinkCategory.PRODUCT)
        assertEquals(emptyList(), tag(product, "Websites/Recipes", "Social/YouTube/Music", "Shopping/Products").added)
        assertEquals(listOf("Shopping/Products/Shoes"), tag(product, "Shopping/Products/Shoes").added)

        val website = env.add("https://a.example/1")
        assertEquals(emptyList(), tag(website, "Shopping/Products/Shoes", "Social/YouTube/Music").added)

        val video = env.add("https://www.youtube.com/watch?v=abc", folder = "Social/YouTube", category = LinkCategory.SOCIAL)
        assertEquals(emptyList(), tag(video, "Social/Instagram/Fitness", "Websites/Music").added)
        assertEquals(listOf("Social/YouTube/Music"), tag(video, "Social/YouTube/Music").added)
    }

    @Test
    fun creatorsFoldersAndBareRootsAreRefused() = runTest {
        val video = env.add("https://www.youtube.com/watch?v=abc", folder = "Social/YouTube", category = LinkCategory.SOCIAL)
        assertEquals(emptyList(), tag(video, "Social/YouTube/Channels", "Social/Instagram/Users", "Social/YouTube").added)
        val website = env.add("https://a.example/1", folder = "Websites/a.example")
        assertEquals(emptyList(), tag(website, "Websites", "websites").added)
    }

    @Test
    fun suggestionsAreNormalizedBeforeUse() = runTest {
        val id = env.add("https://a.example/1")
        assertEquals(listOf("Websites/Recipes"), tag(id, "web > recipes").added)
        assertEquals(emptyList(), tag(id, "  ", "///").added)
    }
}
