package com.stashista.core.share

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SharedCreator
import com.stashista.core.model.SharedPrice
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StashistaFileRoundTripTest {

    private val bench = ReadBench()

    @Test
    fun everythingSharedComesBack() = runBlocking {
        val full = link(
            "https://a.example/1?id=7", "Red \"shoes\" \\ 😀", "क्‍ष line", LinkCategory.PRODUCT, listOf("Shopping/Shoes", "Gifts"),
            "A", SharedCreator("instagram", "asha.k"),
        ).copy(price = SharedPrice("1299", "1999.5", "₹", sold = true, approx = true), imageUrl = "https://a.example/1.jpg")
        val plain = link("https://b.example/")
        val photo = jpeg(512)
        // The parent "Shopping" is added; the same folder in another spelling is not written twice.
        val staged = bench.ok(written(profile(photo), listOf("Shopping/Shoes", "Gifts", "gifts", "Empty"), listOf(full, link("tel:123"), plain)))

        assertEquals(listOf("Shopping", "Shopping/Shoes", "Gifts", "Empty"), staged.folders())
        assertEquals(listOf(full.copy(price = full.price!!.copy(currency = "INR")), plain), staged.links().toList())
        assertEquals(listOf(2, 4, 0), listOf(staged.linkCount, staged.folderCount, staged.skipped))
        assertEquals(profile().copy(photoJpeg = null), staged.profile.copy(photoJpeg = null))
        assertArrayEquals(photo, staged.profile.photoJpeg)
        staged.discard()
    }

    @Test
    fun trackersLoginNamesAndUnlistedFoldersAreNotWritten() = runBlocking {
        val staged = bench.ok(written(profile(), listOf("A"), listOf(link("https://me:pw@a.example/x?utm_source=y&id=1", folders = listOf("Secret", "A")))))
        val link = staged.links().toList().single()
        assertEquals("https://a.example/x?id=1", link.url)
        assertEquals(listOf("A"), link.folders)
        staged.discard()
    }
}
