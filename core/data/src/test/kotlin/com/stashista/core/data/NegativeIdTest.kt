package com.stashista.core.data

import com.stashista.core.model.Outcome
import com.stashista.core.model.fake.FakeStagedImport
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A snapshot row's ID is the row number negated, so it can never match a library link (PLAN 4.6). */
@RunWith(RobolectricTestRunner::class)
class NegativeIdTest {
    @Test
    fun libraryCallsNeverFindOrChangeSnapshotRows() = envTest { e ->
        val lib = e.links.save(link("https://a.test/lib", title = "Library")).id // id 1, like the first snapshot row
        val saved = (e.profiles.saveSnapshot(FakeStagedImport(sharedProfile(), listOf(sharedLink("https://a.test/1", "A"), sharedLink("https://a.test/2", "A")))) as Outcome.Ok).value
        val rows = SavedProfileFolderSource(e.db, saved.id, false).observeLinks(null).first()
        assertTrue(rows.size == 2 && rows.all { it.id < 0 })
        val before = e.links.get(lib)
        rows.forEach { row ->
            assertNull(e.links.get(row.id))
            assertNull(e.links.mutate(row.id) { it.copy(title = "changed") })
            e.links.delete(listOf(row.id))
            e.links.setInCart(listOf(row.id), true)
        }
        assertEquals(before, e.links.get(lib))
        assertEquals(1L, e.count("links"))
        assertEquals(2L, e.count("saved_links"))
        assertFalse(e.links.get(lib)!!.inCart)
    }
}
