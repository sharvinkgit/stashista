package com.stashista.core.ui

import com.stashista.core.model.shelf.TagHints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class ShownTagTest {
    @Test @Config(qualifiers = "hi") fun everyBuiltInTagHasItsOwnWordAndTheUsersTagsHaveNone() {
        assertEquals(emptyList<String>(), TagHints.all.filter { tagRes(it) == null })
        assertEquals("पार्टी", RuntimeEnvironment.getApplication().getString(tagRes("Party")!!))
        assertNull(tagRes("My party"))
        assertNull(tagRes("party")) // typed by the person: the folder keeps its own spelling
    }
}
