package com.stashista.core.data

import com.stashista.core.model.FolderSource
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.TagSource
import app.cash.turbine.test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What every [FolderSource] promises. Subclass and implement [source] over a source holding: a link in "Social/Instagram"
 * tagged "Shopping/Products". The profile sources run the same contract (ProfileFolderSourceContractTest).
 */
abstract class FolderSourceContract {
    abstract suspend fun source(): FolderSource

    /** Announces a commit that changes nothing in the source's data, so a flow must not emit again. */
    open fun noise() {}

    /** Deletes what the source shows; false when the source cannot go away (the library). */
    open suspend fun removeSource(): Boolean = false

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
    fun firstValueComesAtOnceAndLaterOnesOnlyOnChange() = runTest {
        val s = source()
        s.observeTree().test {
            awaitItem()
            noise()
            Thread.sleep(150)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        s.observeLinks(null).test {
            awaitItem()
            noise()
            Thread.sleep(150)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun infoIsNullAfterTheSourceIsDeleted() = runTest {
        val s = source()
        if (!removeSource()) return@runTest
        assertNull(s.observeInfo().first())
    }

    @Test
    fun infoAndAbilitiesAreSet() = runTest {
        val s = source()
        assertNotNull(s.observeInfo().first())
        assertTrue(s.abilities.isNotEmpty())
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
