package com.stashista.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Pins v1.2 `DuplicateGuard.keyOf` (reference domain/DuplicateGuard.kt:48-226). */
class CanonicalKeyTest {

    private fun key(expected: String, url: String) = assertEquals(expected, CanonicalKeys.keyOf(url), "keyOf($url)")

    private fun same(vararg urls: String) {
        val keys = urls.map { CanonicalKeys.keyOf(it) }
        assertEquals(1, keys.toSet().size, "expected one key, got $keys")
        assert(keys.first().isNotEmpty())
    }

    private fun different(a: String, b: String) = assertNotEquals(CanonicalKeys.keyOf(a), CanonicalKeys.keyOf(b), "$a vs $b")

    @Test
    fun notAWebAddressGivesEmptyKey() {
        listOf("", "   ", "not a url", "ftp://x.com", "mailto:x@y.com", "http://foo", "javascript:alert(1)").forEach { key("", it) }
    }

    @Test
    fun instagram_b03() {
        key("instagram:media:CxAbC123", "https://www.instagram.com/p/CxAbC123/")
        same(
            "https://www.instagram.com/p/CxAbC123/", "https://instagram.com/reel/CxAbC123/?igsh=x", "https://www.instagram.com/reels/CxAbC123/",
            "https://www.instagram.com/tv/CxAbC123", "https://www.instagram.com/someone/p/CxAbC123/", "https://www.instagram.com/someone/reel/CxAbC123",
            "https://m.instagram.com/p/CxAbC123/", "https://instagr.am/p/CxAbC123/",
        )
        different("https://www.instagram.com/p/CxAbC123/", "https://www.instagram.com/p/cxabc123/") // shortcodes are case sensitive
        key("instagram:story:3141592653589793238", "https://www.instagram.com/stories/someuser/3141592653589793238/")
        key("instagram.com/stories/someuser", "https://www.instagram.com/stories/someuser/")
        key("instagram:user:someuser", "https://www.instagram.com/SomeUser/")
        key("instagram.com/explore", "https://www.instagram.com/explore/")
        key("instagram.com", "https://www.instagram.com/")
        key("instagram.com/p", "https://www.instagram.com/p/")
        key("instagram.com/share/reel/AbCdEf", "https://www.instagram.com/share/reel/AbCdEf") // share token is not the media code
        key("instagram.com/a/b/p/Code", "https://www.instagram.com/a/b/p/Code") // marker too deep
    }

    @Test
    fun youtube_b04() {
        key("youtube:video:dQw4w9WgXcQ", "https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        same(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ", "https://youtu.be/dQw4w9WgXcQ?t=10", "https://m.youtube.com/watch?v=dQw4w9WgXcQ&list=PL1",
            "https://www.youtube.com/shorts/dQw4w9WgXcQ", "https://www.youtube.com/live/dQw4w9WgXcQ", "https://www.youtube.com/embed/dQw4w9WgXcQ",
            "https://www.youtube.com/v/dQw4w9WgXcQ", "https://www.youtube.com/e/dQw4w9WgXcQ", "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ",
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ&si=abc",
        )
        key("youtube.com/watch?v=short", "https://www.youtube.com/watch?v=short")
        key("youtube:channel:@somechannel", "https://www.youtube.com/@SomeChannel")
        key("youtube:channel:@somechannel", "https://www.youtube.com/@SomeChannel/videos")
        key("youtube.com/@a/videos/x", "https://www.youtube.com/@a/videos/x")
        key("youtube:channel:UCabc", "https://www.youtube.com/channel/UCabc")
        key("youtube:playlist:PL123", "https://www.youtube.com/playlist?list=PL123")
        key("youtube.com/playlist", "https://www.youtube.com/playlist")
        key("youtube.com", "https://www.youtube.com/")
        key("youtu.be", "https://youtu.be/")
        different("https://youtu.be/dQw4w9WgXcQ", "https://youtu.be/aQw4w9WgXcQ")
    }

    @Test
    fun tiktok_b05() {
        key("tiktok:video:7234567890123456789", "https://www.tiktok.com/@user/video/7234567890123456789")
        same("https://www.tiktok.com/@user/video/7234567890123456789", "https://www.tiktok.com/@other/photo/7234567890123456789", "https://www.tiktok.com/v/7234567890123456789")
        key("tiktok:user:@user", "https://www.tiktok.com/@User")
        key("tiktok:user:@user", "https://www.tiktok.com/@user/")
        key("tiktok.com/@user/likes", "https://www.tiktok.com/@user/likes")
        key("tiktok.com/@user/video/12", "https://www.tiktok.com/@user/video/12") // fewer than 3 digits
        key("vm.tiktok.com/ZMabc", "https://vm.tiktok.com/ZMabc") // short link: keyed by URL until resolved
    }

    @Test
    fun xTwitter_b05() {
        key("x:status:1234567890", "https://x.com/user/status/1234567890")
        same(
            "https://x.com/user/status/1234567890", "https://twitter.com/User/status/1234567890?s=20", "https://mobile.twitter.com/user/status/1234567890",
            "https://fxtwitter.com/user/status/1234567890", "https://vxtwitter.com/user/status/1234567890", "https://fixupx.com/user/status/1234567890",
            "https://x.com/i/web/status/1234567890",
        )
        key("x:user:someuser", "https://x.com/SomeUser")
        key("x.com/home", "https://x.com/home")
        key("x.com/user/status/abc", "https://x.com/user/status/abc")
    }

    @Test
    fun facebook_b05() {
        key("facebook:video:123456789", "https://www.facebook.com/reel/123456789")
        same("https://www.facebook.com/reel/123456789", "https://www.facebook.com/watch/?v=123456789", "https://www.facebook.com/someone/videos/123456789",
            "https://fb.com/reel/123456789", "https://mbasic.facebook.com/reel/123456789", "https://m.facebook.com/reel/123456789")
        key("facebook.com/someone/posts/pfbid0abc", "https://www.facebook.com/someone/posts/pfbid0abc")
        key("facebook.com/share/r/AbCd", "https://www.facebook.com/share/r/AbCd/")
        key("facebook.com/profile.php?id=100", "https://www.facebook.com/profile.php?id=100")
        key("fb.watch/abc", "https://fb.watch/abc")
    }

    @Test
    fun pinterestThreadsReddit_b05() {
        key("pinterest:pin:123456789", "https://www.pinterest.com/pin/123456789/")
        same("https://www.pinterest.com/pin/123456789/", "https://in.pinterest.com/pin/123456789/", "https://www.pinterest.co.uk/pin/123456789/")
        key("pin.it/abc", "https://pin.it/abc")
        key("pinterest.com/pin/abc", "https://www.pinterest.com/pin/abc/")
        key("pinterest.com/user/board", "https://www.pinterest.com/user/board/")
        key("threads:post:Cabc123", "https://www.threads.net/@user/post/Cabc123")
        key("threads:post:Cabc123", "https://www.threads.com/@other/post/Cabc123")
        key("reddit:post:abc123", "https://www.reddit.com/r/sub/comments/AbC123/title_here/")
        same("https://www.reddit.com/r/sub/comments/AbC123/title_here/", "https://old.reddit.com/r/sub/comments/abc123/other_title", "https://redd.it/AbC123")
        key("reddit.com/r/sub", "https://www.reddit.com/r/sub/")
        key("redd.it", "https://redd.it/")
    }

    @Test
    fun shopItems_b06() {
        key("amazon.in:asin:B08N5WRWNW", "https://www.amazon.in/dp/B08N5WRWNW")
        same(
            "https://www.amazon.in/dp/B08N5WRWNW", "https://www.amazon.in/Some-Product-Name/dp/b08n5wrwnw/ref=x?th=1", "https://www.amazon.in/gp/product/B08N5WRWNW",
            "https://www.amazon.in/d/B08N5WRWNW", "https://www.amazon.in/exec/obidos/asin/B08N5WRWNW", "https://amazon.in/dp/B08N5WRWNW?psc=1&qid=5",
        )
        different("https://www.amazon.in/dp/B08N5WRWNW", "https://www.amazon.com/dp/B08N5WRWNW") // key is per host
        key("amazon.co.uk:asin:B08N5WRWNW", "https://www.amazon.co.uk/dp/B08N5WRWNW")
        key("smile.amazon.com:asin:B08N5WRWNW", "https://smile.amazon.com/dp/B08N5WRWNW")
        key("amazon.in/dp/short", "https://www.amazon.in/dp/short")
        key("amazon.in/s?k=phone", "https://www.amazon.in/s?k=phone&crid=1")
        key("amzn.in/d/abc", "https://amzn.in/d/abc")

        key("flipkart.com:item:MOBABC123", "https://www.flipkart.com/some-product/p/itm1234abcd?pid=MOBABC123&lid=LSTx")
        key("flipkart.com:item:ITMABCDEF1234", "https://www.flipkart.com/x/p/itmABCDEF1234")
        key("flipkart.com:item:A1", "https://dl.flipkart.com/dl/x/p/itm123?pid=A1")
        key("flipkart.com/x/itmABC", "https://www.flipkart.com/x/itmABC") // no /p/

        key("myntra.com:item:12345678", "https://www.myntra.com/tshirts/brand/brand-name-slug/12345678/buy")
        key("myntra.com/tshirts/brand/slug/12345678", "https://www.myntra.com/tshirts/brand/slug/12345678")
    }

    @Test
    fun genericKey_b07() {
        key("example.com/a/b", "https://www.example.com/a/b/")
        key("example.com", "https://example.com/")
        key("example.com", "https://example.com")
        key("example.com/Path", "https://EXAMPLE.com/Path") // path keeps its case
        key("example.com/p?a=1&b=2", "https://example.com/p?b=2&a=1")
        key("example.com/p?id=7", "https://example.com/p?ref=x&id=7")
        key("example.com/p?id=7", "https://example.com/p?utm_source=x&id=7&fbclid=1&gclid=2&spm=3&mibextid=4")
        key("example.com/a", "https://example.com/a#frag")
        key("example.com/p?id", "https://example.com/p?id=")
        key("example.com/p?a=1&a=2", "https://example.com/p?a=2&a=1")
        key("example.com/p?B=1&a=2", "https://example.com/p?a=2&B=1") // sorted by raw name, ordinal
        key("example.com/p?id=7", "https://example.com/p?Ref=x&id=7") // ignored list is case-insensitive
        key("example.com/s?q=a b", "https://example.com/s?q=a+b")
        key("example.com/s?q=a b", "https://example.com/s?q=a%20b")
        key("blog.example.com/x", "https://blog.example.com/x")
        key("example.com/x", "https://m.example.com/x")
        key("example.com/x", "https://web.example.com/x")
        key("example.com/x", "https://mbasic.example.com/x")
        key("example.com/x", "https://www.m.example.com/x")
        key("web.com", "https://www.web.com/")
        key("example.com/x", "http://example.com/x") // scheme is not part of the key
        key("example.com/a", "example.com/a")
        key("example.com/a", "look at https://example.com/a now")
        key("example.com/a", "https://www.google.com/url?q=https%3A%2F%2Fexample.com%2Fa")
    }

    @Test
    fun differentProductsOrPostsAreNeverDuplicates() {
        different("https://shop.example.com/product/1", "https://shop.example.com/product/2")
        different("https://www.example.com/item?id=1", "https://www.example.com/item?id=2")
        different("https://www.example.com/a", "https://www.example.com/a/b")
        different("https://www.instagram.com/p/AAA/", "https://www.instagram.com/p/BBB/")
        different("https://x.com/u/status/111", "https://x.com/u/status/222")
        different("https://www.flipkart.com/a/p/itm1?pid=P1", "https://www.flipkart.com/a/p/itm1?pid=P2")
        different("https://shop-a.com/p/1", "https://shop-b.com/p/1")
    }

    // change: v1.2 dropped the port, so two local servers on one host collided as duplicates.
    @Test
    fun nonDefaultPortIsPartOfTheKey() {
        different("http://localhost:8080/x", "http://localhost:9090/x")
        different("https://example.com:8443/a", "https://example.com/a")
        key("localhost:8080/x", "http://localhost:8080/x")
        key("example.com:8443/a", "https://www.example.com:8443/a")
        same("https://example.com:443/a", "https://example.com/a") // the default port is not part of the key
        same("http://example.com:80/a", "http://example.com/a")
    }

    @Test
    fun keyIsStable() {
        listOf(
            "https://www.instagram.com/p/CxAbC123/", "https://youtu.be/dQw4w9WgXcQ", "https://example.com/p?b=2&a=1",
            "https://www.amazon.in/dp/B08N5WRWNW",
        ).forEach { assertEquals(CanonicalKeys.keyOf(it), CanonicalKeys.keyOf(it)) }
    }
}
