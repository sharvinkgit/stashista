package com.stashista.core.data

import com.stashista.core.model.FolderSource
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.TagSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What every [FolderSource] promises. Subclass and implement [source] over a source holding: a link in "Social/Instagram"
 * tagged "Shopping/Products". P4 reuses this for profile sources.
 */
abstract class FolderSourceContract {
    abstract suspend fun source(): FolderSource

    @Test
    fun treeCountsDistinctLinksAndTotalsNeverBelowDirect() = runTest {
        val tree = source().observeTree().first()
        tree.nodes.forEach { assertTrue(it.path, it.totalLinks >= it.directLinks && it.directLinks >= 0) }
        assertTrue(tree.linkCount >= 1)
        assertEquals(tree.nodes.map { it.path }.toSet().size, tree.nodes.size)
    }

    @Test
    fun linksOfAFolderIncludeItsSubtreeAndTags() = runTest {
        val s = source()
        val everything = s.observeLinks(null).first()
        assertEquals(s.observeTree().first().linkCount, everything.size)
        val social = s.observeLinks("Social").first()
        assertTrue(social.isNotEmpty())
        assertTrue(s.observeLinks("Shopping/Products").first().any { it in social }) // the tagged link
    }

    @Test
    fun infoAndAbilitiesAreSet() = runTest {
        val s = source()
        assertNotNull(s.observeInfo().first())
        assertTrue(s.abilities.isNotEmpty() && SourceAbility.COPY_OUT in s.abilities)
    }
}

@RunWith(RobolectricTestRunner::class)
class LibraryFolderSourceContractTest : FolderSourceContract() {
    override suspend fun source(): FolderSource {
        val env = Env(CoroutineScope(Dispatchers.Unconfined))
        val id = env.links.save(link("https://a.test/1", folder = "Social/Instagram")).id
        env.links.addTag(listOf(id), "Shopping/Products", TagSource.USER)
        return LibraryFolderSource(env.db, env.links)
    }
}
