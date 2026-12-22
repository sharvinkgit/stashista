package com.stashista.core.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class FallbackTitleTest {
    private fun title(url: String, social: String? = null, image: Boolean = false) =
        LinkDetails.fallbackTitle(null, url, "example.com", social, image)

    @Test fun pagesWithoutATitleGetAPlainName_a23() {
        assertEquals("Instagram reel", title("https://www.instagram.com/reel/abc/", "Instagram"))
        assertEquals("Instagram post", title("https://www.instagram.com/p/abc/", "Instagram"))
        assertEquals("YouTube video", title("https://youtu.be/abc", "YouTube"))
        assertEquals("Reddit link", title("https://reddit.com/r/x", "Reddit"))
        // As in v1.2: the site name stands in, "Untitled link" only when there is none.
        assertEquals("example.com", title("https://example.com/x"))
        assertEquals("Untitled link", LinkDetails.fallbackTitle(null, "https://example.com/x", "", null, false))
    }

    @Test fun picturesUseTheFileNameElseTheDomain_a23_c04() {
        assertEquals("red mango", title("https://example.com/red-mango.jpg", image = true))
        assertEquals("Image from example.com", title("https://example.com/12.jpg", image = true))
    }
}
