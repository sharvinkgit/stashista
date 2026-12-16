package com.stashista.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShareConfigTest {

    @Test
    fun ownLinksAreFound() {
        assertEquals("https://sharvinkgit.github.io/l#", ShareConfig.LINK_PREFIX)
        assertEquals("x", ShareConfig.payloadOf("https://sharvinkgit.github.io/l#x"))
        assertTrue(ShareConfig.isOwnLink("HTTPS://SharvinKGit.GitHub.IO/l#AbC-_"))
        assertEquals("AbC-_", ShareConfig.payloadOf("HTTPS://SharvinKGit.GitHub.IO/l#AbC-_"))
        assertTrue(ShareConfig.isOwnLink("https://sharvinkgit.github.io:443/l#x"))
    }

    @Test
    fun everythingElseIsNot() {
        listOf(
            "https://sharvinkgit.github.io/login#x",
            "https://sharvinkgit.github.io/l/#x",
            "https://sharvinkgit.github.io/l/x#y",
            "https://sharvinkgit.github.io/l?x#y",
            "https://sharvinkgit.github.io/l",
            "https://sharvinkgit.github.io/l#",
            "http://sharvinkgit.github.io/l#x",
            "sharvinkgit.github.io/l#x",
            "https://user@sharvinkgit.github.io/l#x",
            "https://sharvinkgit.github.io@evil.example/l#x",
            "https://other.github.io/l#x",
            "https://sharvinkgit.github.io.evil.example/l#x",
            "https://sharvinkgit.github.io:8443/l#x",
            "stashista://l/x",
            "",
        ).forEach {
            assertFalse(ShareConfig.isOwnLink(it), it)
            assertNull(ShareConfig.payloadOf(it), it)
        }
    }
}
