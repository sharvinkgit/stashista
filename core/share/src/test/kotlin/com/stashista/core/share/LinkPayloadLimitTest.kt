package com.stashista.core.share

import com.stashista.core.model.Decoded
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SharedCreator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LinkPayloadLimitTest {

    private val codec = DefaultLinkPayloadCodec()

    @Test
    fun theLargestLegalLinkStaysUnderTheReadersCap() {
        val url = "https://www.instagram.com/p/".let { it + "a".repeat(2_048 - it.length) }
        val link = link(
            url = url,
            title = "😀".repeat(200), // 4 bytes each, the most UTF-8 needs
            description = "😀".repeat(300),
            category = LinkCategory.SOCIAL,
            folders = listOf(List(10) { "😀".repeat(60) }.joinToString("/")),
            siteName = "😀".repeat(60),
            creator = SharedCreator("instagram", "c".repeat(60)),
        )
        val payload = codec.encode(link)!!
        val size = jsonOf(payload).toByteArray().size
        assertTrue("$size bytes", size in 6_700..8_192) // nothing was dropped
        assertEquals(Decoded.Ok(link), codec.decode(payload))
    }
}
