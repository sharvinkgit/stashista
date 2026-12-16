package com.stashista.core.domain

import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.SourceInfo
import com.stashista.core.model.fake.FakeFolderSource
import com.stashista.core.model.fake.fakeLink
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** PLAN 4.3 `copyIntoLibrary`: no page reads, duplicate check, nothing the owner did comes along. */
class CopyIntoLibraryTest {
    private val env = SaveEnv()

    @After
    fun close() = env.close()

    private fun row(id: Long, url: String) = fakeLink(url, "Title $id").copy(id = -id, canonicalKey = "x", inCart = true, titleLocked = true)

    private fun source(vararg rows: com.stashista.core.model.LinkItem) = FakeFolderSource(
        FolderSourceRef.SavedProfile(1), setOf(SourceAbility.COPY_OUT), flowOf(SourceInfo("P", null, null, null)), flowOf(rows.toList()),
    )

    @Test
    fun newLinksAreAddedKnownOnesAreCountedAndBothComeBackAsIds() = runTest {
        val known = env.repo.save(fakeLink("https://example.com/a", "Mine").copy(canonicalKey = CanonicalKeys.keyOf("https://example.com/a"))).id
        val src = source(row(1, "https://example.com/a?utm_source=z"), row(2, "https://example.com/b"), row(3, "javascript:alert(1)"))
        val r = env.pipeline.copyIntoLibrary(src, setOf(-1, -2, -3), "Mine")
        assertEquals(1, r.added)
        assertEquals(1, r.alreadySaved)
        assertEquals(2, r.linkIds.size)
        assertTrue(known in r.linkIds)
        assertEquals(0, env.sites.http.requestCount)
        val added = env.repo.all.value.single { it.url == "https://example.com/b" }
        assertEquals("Mine", added.folderPath)
        assertTrue(added.userSorted)
        assertFalse(added.inCart)
        assertFalse(added.titleLocked)
        assertEquals(CanonicalKeys.keyOf("https://example.com/b"), added.canonicalKey)
    }

    @Test
    fun rowsNotAskedForStayBehind() = runTest {
        val r = env.pipeline.copyIntoLibrary(source(row(1, "https://example.com/a"), row(2, "https://example.com/b")), setOf(-2), null)
        assertEquals(1, r.added)
        assertEquals(listOf("https://example.com/b"), env.repo.all.value.map { it.url })
        assertFalse(env.repo.all.value.single().userSorted)
    }
}
