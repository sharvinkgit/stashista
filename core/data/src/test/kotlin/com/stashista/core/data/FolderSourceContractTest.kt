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

    /** Adds one link to what the source shows. */
    abstract suspend fun change()

    abstract val expectedAbilities: Set<SourceAbility>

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
            val first = awaitItem()
            noise() // no data change: no emission, so the next item is the one after change()
            change()
            assertEquals(first.linkCount + 1, awaitItem().linkCount)
            cancelAndIgnoreRemainingEvents()
        }
        s.observeLinks(null).test {
            val first = awaitItem()
            noise()
            change()
            assertEquals(first.size + 1, awaitItem().size)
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
        assertEquals(expectedAbilities, s.abilities)
    }
}

@RunWith(RobolectricTestRunner::class)
class LibraryFolderSourceContractTest : FolderSourceContract() {
    private lateinit var env: Env
    override val expectedAbilities = setOf(
        SourceAbility.EDIT_FOLDERS, SourceAbility.EDIT_LINKS, SourceAbility.ORGANIZE,
        SourceAbility.COPY_OUT, SourceAbility.SHARE, SourceAbility.PICTURES_AT_ONCE,
    )

    override suspend fun source(): FolderSource {
        env = Env(CoroutineScope(Dispatchers.Unconfined))
        val id = env.links.save(link("https://a.test/1", folder = "Social/Instagram")).id
        env.links.addTag(listOf(id), "Shopping/Products", TagSource.USER)
        return LibraryFolderSource(env.db, env.links)
    }

    override fun noise() = env.db.notifyChanged("links", "folders")
    override suspend fun change() { env.links.save(link("https://a.test/${System.nanoTime()}", folder = "Other")) }
}
