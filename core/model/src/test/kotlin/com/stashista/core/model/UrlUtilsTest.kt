package com.stashista.core.model

import java.net.URLEncoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pins the v1.2 behaviour of `UrlUtils` (reference domain/UrlUtils.kt). Expected values come from reading that code. */
class UrlUtilsTest {

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun assertNormalizes(expected: String?, input: String) =
        assertEquals(expected, UrlUtils.normalizeUrl(input), "normalizeUrl($input)")

    @Test
    fun normalizeAddsSchemeAndLowercasesHost() {
        assertNormalizes("https://example.com/a", "https://example.com/a")
        assertNormalizes("https://example.com/", "example.com")
        assertNormalizes("https://example.com/Path", "EXAMPLE.com/Path")
        assertNormalizes("https://example.com/x", "//example.com/x")
        assertNormalizes("https://example.com/X", "HTTPS://Example.com/X")
        assertNormalizes("http://example.com/Foo", "HTTP://EXAMPLE.COM/Foo")
        assertNormalizes("https://example.com/x", "https://example.com:443/x")
        assertNormalizes("https://example.com/path/", "https://example.com/path/")
    }

    @Test
    fun normalizeRejectsUnusableInput() {
        assertNormalizes(null, "")
        assertNormalizes(null, "   ")
        assertNormalizes(null, "ftp://example.com")
        assertNormalizes(null, "mailto:a@b.com")
        assertNormalizes(null, "javascript:alert(1)")
        assertNormalizes(null, "intent://scan/#Intent;scheme=zxing;end")
        assertNormalizes(null, "not a url")
        assertNormalizes(null, "http://foo/bar") // host without a dot
        assertNormalizes(null, "https://")
    }

    @Test
    fun normalizeKeepsLocalAddresses_a09() {
        // They can be saved; FIX-13 (never fetching them) is GuardedHttp's job.
        assertNormalizes("https://localhost:8080/", "localhost:8080")
        assertNormalizes("http://192.168.1.1/admin", "http://192.168.1.1/admin")
        assertNormalizes("https://[::1]/x", "https://[::1]/x")
    }

    @Test
    fun normalizeTrimsWrappersAndPunctuation() {
        assertNormalizes("https://example.com/x", "<https://example.com/x>")
        assertNormalizes("https://example.com/x", "\"https://example.com/x\"")
        assertNormalizes("https://example.com/x", "  https://example.com/x.  ")
        assertNormalizes("https://example.com/x", "https://example.com/x!!!")
        assertNormalizes("https://example.com/a", "https://example.com/a b") // free text: first URL wins
    }

    @Test
    fun normalizeIsIdempotent() {
        listOf(
            "example.com", "https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=abc",
            "https://www.amazon.in/dp/B08N5WRWNW/ref=sr_1_1?crid=1&keywords=phone",
            "https://example.com/a?utm_source=x&id=5#:~:text=hi", "https://example.com/a b",
            "https://www.google.com/url?q=" + enc("https://example.com/p?utm_source=x"),
        ).forEach { raw ->
            val once = UrlUtils.normalizeUrl(raw)!!
            assertEquals(once, UrlUtils.normalizeUrl(once), raw)
        }
    }

    @Test
    fun trackingParametersAreRemoved_a11() {
        assertNormalizes("https://example.com/a?id=5", "https://example.com/a?utm_source=x&id=5")
        assertNormalizes("https://example.com/a", "https://example.com/a?utm_source=x&UTM_Medium=y")
        assertNormalizes("https://example.com/", "https://example.com/?fbclid=abc")
        assertNormalizes("https://example.com/a?id=5", "https://example.com/a?gclid=1&igsh=2&id=5&msclkid=3")
        assertNormalizes("https://www.youtube.com/watch?v=dQw4w9WgXcQ", "https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=abc&feature=share&pp=x")
        assertNormalizes("https://youtu.be/dQw4w9WgXcQ", "https://youtu.be/dQw4w9WgXcQ?si=xyz")
        assertNormalizes("https://open.spotify.com/track/abc", "https://open.spotify.com/track/abc?si=zzz")
        assertNormalizes("https://x.com/user/status/123", "https://x.com/user/status/123?s=20&t=abc")
        assertNormalizes("https://twitter.com/user/status/123", "https://twitter.com/user/status/123?s=20")
    }

    @Test
    fun sitesSpecificParametersStayOnOtherSites() {
        assertNormalizes("https://example.com/?s=shoes", "https://example.com/?s=shoes")
        assertNormalizes("https://example.com/watch?si=1&feature=2", "https://example.com/watch?si=1&feature=2")
        assertNormalizes("https://example.com/p?ref=home", "https://example.com/p?ref=home") // only Amazon drops ref
        assertNormalizes("https://example.com/?t=5", "https://example.com/?t=5")
    }

    @Test
    fun amazonTrackingAndRefSegment() {
        assertNormalizes(
            "https://www.amazon.in/dp/B08N5WRWNW?keywords=phone",
            "https://www.amazon.in/dp/B08N5WRWNW/ref=sr_1_1?crid=1&qid=2&sr=8-1&keywords=phone",
        )
        assertNormalizes("https://www.amazon.com/dp/B000", "https://www.amazon.com/dp/B000?ref=abc&pf_rd_x=1&pd_rd_y=2")
        assertNormalizes("https://www.amazon.co.uk/dp/B000?tag=foo", "https://www.amazon.co.uk/dp/B000?tag=foo")
        assertNormalizes("https://www.amazon.in/dp/B000/", "https://www.amazon.in/dp/B000/")
        assertNormalizes("https://www.amazon.in/ref=nav", "https://www.amazon.in/ref=nav") // a single segment is kept
    }

    @Test
    fun textFragmentsAreDropped() {
        assertNormalizes("https://example.com/a", "https://example.com/a#:~:text=hello")
        assertNormalizes("https://example.com/a#section", "https://example.com/a#section")
    }

    @Test
    fun redirectWrappersAreUnwrapped_a10() {
        val inner = "https://example.com/p"
        assertNormalizes("https://example.com/p", "https://www.google.com/url?q=" + enc("$inner?utm_source=x") + "&sa=U")
        assertNormalizes("https://example.com/p", "https://www.google.co.in/url?url=" + enc(inner))
        assertNormalizes("https://example.com/p", "https://l.facebook.com/l.php?u=" + enc(inner) + "&h=abc")
        assertNormalizes("https://example.com/p", "https://lm.facebook.com/l.php?u=" + enc(inner))
        assertNormalizes("https://example.com/p", "https://l.messenger.com/l.php?u=" + enc(inner))
        assertNormalizes("https://example.com/p", "https://l.instagram.com/?u=" + enc(inner))
        assertNormalizes("https://example.com/p", "https://l.threads.net/?u=" + enc(inner))
        assertNormalizes("https://example.com/p", "https://www.youtube.com/redirect?q=" + enc(inner) + "&event=video")
        assertNormalizes("https://example.com/p", "https://out.reddit.com/t3_abc?url=" + enc(inner))
        assertNormalizes("https://example.com/p", "https://www.linkedin.com/redir/redirect/?url=" + enc(inner))
        assertNormalizes("https://example.com/p", "https://href.li/?$inner")
    }

    @Test
    fun redirectUnwrapStopsAtThreeLevels() {
        fun wrap(u: String) = "https://www.google.com/url?q=" + enc(u)
        val three = wrap(wrap(wrap("https://example.com/p")))
        assertNormalizes("https://example.com/p", three)
        val four = wrap(three)
        val result = UrlUtils.normalizeUrl(four)!!
        assertTrue(result.startsWith("https://www.google.com/url?q="), result) // the innermost wrapper stays
    }

    @Test
    fun nonRedirectWrappersAreLeftAlone() {
        assertNormalizes("https://www.google.com/search?q=shoes", "https://www.google.com/search?q=shoes")
        assertNormalizes("https://www.google.com/url?q=foo", "https://www.google.com/url?q=foo") // target is not http
        assertNormalizes("https://www.google.com/url?q=" + enc("javascript:alert(1)"), "https://www.google.com/url?q=" + enc("javascript:alert(1)"))
    }

    @Test
    fun extractUrlFromText_a07() {
        fun ex(expected: String?, text: String?) = assertEquals(expected, UrlUtils.extractUrl(text), "extractUrl($text)")
        ex("https://example.com/a", "Check this out https://example.com/a via @app")
        ex("https://example.com/a", "(see https://example.com/a)")
        ex("https://en.wikipedia.org/wiki/Foo_(bar)", "https://en.wikipedia.org/wiki/Foo_(bar)")
        ex("https://example.com/x", "Wow!! https://example.com/x!!!")
        ex("https://example.com/x", "\"https://example.com/x\"")
        ex("https://example.com/x", "“https://example.com/x”")
        ex("https://example.com/x", "https://example.com/x。")
        ex("https://a.com/1", "see https://a.com/1 and https://b.com/2")
        ex("https://www.instagram.com/reel/Cabc123/", "Look at this reel https://www.instagram.com/reel/Cabc123/?igsh=MWx4 enjoy")
        ex("https://example.com/shoes", "Visit example.com/shoes today")
        ex("https://example.com/", "just example.com")
        ex("https://example.com/", "Visit example.com.") // trailing dot cut
        ex(null, null)
        ex(null, "")
        ex(null, "   ")
        ex(null, "no link here")
        ex(null, "version 1.2.3")
        ex(null, "mail me at bob@example.com")
        ex(null, "javascript:alert(1)")
        ex(null, "http://nodot")
    }

    @Test
    fun fileNamesAreNotDomains_a07() {
        listOf("photo.jpg", "send notes.txt please", "report.pdf", "archive.zip", "main.kt", "style.css", "x.JSON", "IMG.HEIC")
            .forEach { assertNull(UrlUtils.extractUrl(it), it) }
        // A real address that merely contains such a word is still found.
        assertEquals("https://example.com/photo.jpg", UrlUtils.extractUrl("https://example.com/photo.jpg"))
    }

    @Test
    fun domainOf() {
        fun d(expected: String, url: String) = assertEquals(expected, UrlUtils.domainOf(url), url)
        d("example.com", "https://www.example.com/x")
        d("facebook.com", "https://m.facebook.com/x")
        d("example.com", "https://mobile.www.example.com")
        d("example.com", "https://m.m.example.com")
        d("www.com", "https://www.com")
        d("m.com", "https://m.com")
        d("blog.example.com", "https://blog.example.com/x")
        d("example.com", "example.com/x")
        d("example.com", "HTTPS://WWW.EXAMPLE.COM")
        d("192.168.0.1", "http://192.168.0.1/")
        d("localhost", "http://localhost:3000")
        d("", "")
        d("", "not a url")
        d("", "ftp://example.com")
    }

    @Test
    fun hostHelpers() {
        assertTrue(UrlUtils.hostMatches("a.example.com", "example.com"))
        assertTrue(UrlUtils.hostMatches("example.com", "example.com"))
        assertFalse(UrlUtils.hostMatches("notexample.com", "example.com"))
        assertEquals("a.example.com", UrlUtils.hostOf("A.Example.com/x"))
        assertNull(UrlUtils.hostOf("ftp://x.com"))
        assertNull(UrlUtils.hostOf("  "))
        assertEquals("https://example.com/", UrlUtils.parseHttpUrl("example.com")?.toString())
        assertNull(UrlUtils.parseHttpUrl("ftp://x.com"))
    }

    @Test
    fun socialAppFor_c03() {
        fun s(expected: String?, url: String) = assertEquals(expected, UrlUtils.socialAppFor(url), url)
        s("Instagram", "https://www.instagram.com/x")
        s("Instagram", "https://instagr.am/p/x")
        s("Instagram", "https://ig.me/x")
        s("Facebook", "https://fb.watch/x")
        s("Facebook", "https://m.facebook.com/x")
        s("Facebook", "https://fb.me/x")
        s("YouTube", "https://youtu.be/x")
        s("YouTube", "https://music.youtube.com/watch?v=x")
        s("YouTube", "https://www.youtube-nocookie.com/embed/x")
        s("X", "https://x.com/a")
        s("X", "https://twitter.com/a")
        s("X", "https://t.co/abc")
        s("X", "https://fixupx.com/a")
        s("WhatsApp", "https://wa.me/123")
        s("Telegram", "https://t.me/x")
        s("TikTok", "https://vm.tiktok.com/x")
        s("Pinterest", "https://pin.it/abc")
        s("Pinterest", "https://in.pinterest.com/pin/1")
        s("Pinterest", "https://www.pinterest.co.uk/")
        s("LinkedIn", "https://lnkd.in/x")
        s("Reddit", "https://old.reddit.com/r/x")
        s("Reddit", "https://redd.it/abc")
        s("Snapchat", "https://www.snapchat.com/add/x")
        s("Threads", "https://threads.net/@x")
        s("Threads", "https://www.threads.com/@x")
        s("Discord", "https://discord.gg/x")
        s(null, "https://example.com")
        s(null, "https://notinstagram.com")
        s(null, "https://instagram.com.evil.com/")
        s(null, "https://evil.com/instagram.com")
        s(null, "")
        s(null, "ftp://instagram.com")
    }

    @Test
    fun everySocialAppIsAKnownFolderName() {
        assertEquals(13, FolderNormalizer.SOCIAL_APPS.size)
        listOf("https://instagram.com/", "https://facebook.com/", "https://youtube.com/", "https://x.com/", "https://wa.me/1", "https://t.me/x",
            "https://tiktok.com/", "https://pinterest.com/", "https://linkedin.com/", "https://reddit.com/", "https://snapchat.com/",
            "https://threads.net/", "https://discord.com/").forEach {
            assertTrue(UrlUtils.socialAppFor(it) in FolderNormalizer.SOCIAL_APPS, it)
        }
    }

    @Test
    fun instagramAndYouTubeShapes() {
        assertTrue(UrlUtils.isInstagram("https://instagram.com/x"))
        assertFalse(UrlUtils.isInstagram("https://youtube.com/x"))
        assertTrue(UrlUtils.isInstagramReel("https://www.instagram.com/reel/abc/"))
        assertTrue(UrlUtils.isInstagramReel("https://www.instagram.com/reels/abc/"))
        assertTrue(UrlUtils.isInstagramReel("https://www.instagram.com/user/reel/abc/"))
        assertTrue(UrlUtils.isInstagramReel("https://www.instagram.com/Reel/abc/"))
        assertFalse(UrlUtils.isInstagramReel("https://www.instagram.com/p/abc/"))
        assertFalse(UrlUtils.isInstagramReel("https://example.com/reel/abc"))
        assertTrue(UrlUtils.isInstagramPostOrStory("https://www.instagram.com/p/abc/"))
        assertTrue(UrlUtils.isInstagramPostOrStory("https://www.instagram.com/stories/u/1/"))
        assertTrue(UrlUtils.isInstagramPostOrStory("https://www.instagram.com/tv/abc/"))
        assertFalse(UrlUtils.isInstagramPostOrStory("https://www.instagram.com/reel/abc/"))
        assertTrue(UrlUtils.isYouTube("https://youtu.be/x"))
        assertFalse(UrlUtils.isYouTube("https://example.com"))
    }

    @Test
    fun imageUrls_c04() {
        fun img(url: String) = assertTrue(UrlUtils.isImageUrl(url), url)
        fun notImg(url: String) = assertFalse(UrlUtils.isImageUrl(url), url)
        img("https://example.com/a.jpg")
        img("https://example.com/a.JPG?x=1")
        img("https://example.com/a.png")
        img("https://example.com/a.svg")
        img("https://example.com/a.heic")
        img("https://example.com/a.webp")
        img("https://example.com/a.jpg/")
        img("https://i.imgur.com/abc")
        img("https://pbs.twimg.com/media/Abc?format=jpg&name=large")
        img("https://i.redd.it/abc.jpg")
        img("https://preview.redd.it/x")
        img("https://i.pinimg.com/736x/ab/cd")
        img("https://images.unsplash.com/photo-1?w=300")
        img("https://i.ytimg.com/vi/x/hq")
        img("https://lh3.googleusercontent.com/abc")
        img("https://scontent.cdninstagram.com/v/t51/abc")
        img("https://scontent.fbcdn.net/v/x")
        img("https://m.media-amazon.com/images/I/71abc._AC_SL1500_.jpg")
        img("https://m.media-amazon.com/images/I/71abc")
        img("https://rukminim2.flixcart.com/image/832/832/x/y")
        img("https://cdn.example.com/photo?format=webp")
        img("https://images.example.com/x?fm=jpg")
        notImg("https://example.com/a.mp4")
        notImg("https://example.com/video.gifv")
        notImg("https://i.imgur.com/abc.mp4")
        notImg("https://i.imgur.com/abc.gifv")
        notImg("https://i.imgur.com/")
        notImg("https://i.redd.it/")
        notImg("https://pbs.twimg.com/profile_images/1/a")
        notImg("https://lh.googleusercontent.com/abc")
        notImg("https://m.media-amazon.com/dp/x")
        notImg("https://example.com/img?format=png") // host has no image/cdn hint
        notImg("https://example.com/page")
        notImg("")
        notImg("ftp://example.com/a.jpg")
    }

    @Test
    fun differentUrlsStayDifferent() {
        assertNotEquals(UrlUtils.normalizeUrl("https://example.com/a"), UrlUtils.normalizeUrl("https://example.com/b"))
        assertNotEquals(UrlUtils.normalizeUrl("https://example.com/a?id=1"), UrlUtils.normalizeUrl("https://example.com/a?id=2"))
    }
}
