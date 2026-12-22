package com.stashista.core.share

import com.stashista.core.model.Decoded
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SharedCreator
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LinkPayloadDropOrderTest {

    @Test
    fun fieldsAreGivenUpInTheAgreedOrder() {
        val codec = DefaultLinkPayloadCodec()
        val random = Random(1)
        val base = "https://www.instagram.com/p/"
        val path = random.letters(2_000)
        val full = link(
            title = random.letters(200),
            description = random.letters(300),
            category = LinkCategory.SOCIAL,
            folders = listOf(List(3) { random.letters(40) }.joinToString("/")),
            siteName = random.letters(60),
            creator = SharedCreator("instagram", random.letters(60)),
        )
        val seen = LinkedHashSet<String>()
        for (length in 1..path.length) {
            val url = base + path.take(length)
            val payload = codec.encode(full.copy(url = url))
            if (payload == null) {
                seen += "null"
                assertTrue("gave up although the address fits", payloadOf("""{"u":"$url","k":"s"}""").length > 1_495)
                continue
            }
            assertTrue(payload.length <= 1_500)
            val got = (codec.decode(payload) as Decoded.Ok).value
            assertEquals(url, got.url)
            // Whatever is still there is complete, apart from the short title.
            assertTrue(got.title in setOf(full.title, full.title.take(80), ""))
            seen += listOfNotNull(
                "d".takeIf { got.description == full.description },
                "f".takeIf { got.folders == full.folders },
                "c".takeIf { got.creator == full.creator },
                "s".takeIf { got.siteName == full.siteName },
                "t".takeIf { got.title == full.title },
                "t80".takeIf { got.title.length == 80 },
            ).joinToString(" ")
        }
        assertEquals(listOf("d f c s t", "f c s t", "c s t", "s t", "t", "t80", "", "null"), seen.toList())
    }
}
