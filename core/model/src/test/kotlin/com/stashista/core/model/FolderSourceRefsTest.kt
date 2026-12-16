package com.stashista.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FolderSourceRefsTest {

    @Test
    fun keysRoundTrip() {
        listOf(
            FolderSourceRef.Library, FolderSourceRef.MyProfile(3), FolderSourceRef.SavedProfile(-7),
            FolderSourceRef.ImportPreview("a:b"),
        ).forEach { assertEquals(it, FolderSourceRefs.decode(FolderSourceRefs.encode(it))) }
        assertEquals("my:3", FolderSourceRefs.encode(FolderSourceRef.MyProfile(3)))
    }

    @Test
    fun anythingElseIsNull() {
        listOf("", "LIB", "my:", "my:x", "my:+3", "my:03", "saved:1.5", "preview:", "other:1", "my3").forEach {
            assertNull(FolderSourceRefs.decode(it), it)
        }
    }
}
