package com.stashista.core.share

import com.stashista.core.model.Decoded
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SharedCreator
import com.stashista.core.model.SharedLink
import com.stashista.core.model.SharedPrice
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What we send. What we refuse to read is in `payload-golden.json` ([LinkPayloadGoldenTest]). */
@RunWith(RobolectricTestRunner::class)
class LinkPayloadCodecTest {

    private val codec = DefaultLinkPayloadCodec()

    private fun roundTrip(link: SharedLink): SharedLink = (codec.decode(codec.encode(link)!!) as Decoded.Ok).value

    @Test
    fun everyFieldSurvivesARoundTrip() {
        val link = link(
            url = "https://www.instagram.com/reel/AbC123/",
            title = "Pasta \"al dente\" \\ 10 min",
            description = "Quick dinner",
            category = LinkCategory.SOCIAL,
            folders = listOf("Food/Recipes/Italian"),
            siteName = "Instagram",
            creator = SharedCreator("instagram", "chef.ana"),
        )
        assertEquals(link, roundTrip(link))
        for (category in LinkCategory.entries) assertEquals(category, roundTrip(link(category = category)).category)
        assertEquals(link(), roundTrip(link()))
        val scripts = link(title = "क्\u200Dष र्\u200Cय తెలుగు தமிழ் 👨\u200D👩\u200D👧 🏖️")
        assertEquals(scripts.title, roundTrip(scripts).title)
        assertEquals("abcgnp.exe", roundTrip(link(title = "abc\u202Egnp.exe")).title)
    }

    /** Threat T4. Fails when a new field of [SharedLink] starts to be written without a decision here. */
    @Test
    fun onlyTheSevenKeysAreWritten() {
        val payload = codec.encode(
            SharedLink(
                url = "https://www.youtube.com/watch?v=abcdefghijk&utm_source=SECRET&si=SECRET",
                title = "T", description = "D", category = LinkCategory.SOCIAL,
                folders = listOf("Main", "SECRET/Second"), siteName = "YouTube",
                price = SharedPrice("SECRET1", "SECRET2", "SECRET3", sold = true, approx = true),
                creator = SharedCreator("youtube", "someone"), imageUrl = "https://example.com/SECRET.jpg",
            ),
        )!!
        val json = jsonOf(payload)
        assertEquals(setOf("u", "k", "t", "d", "f", "s", "c"), JSONObject(json).keys().asSequence().toSet())
        assertEquals(
            """{"u":"https://www.youtube.com/watch?v=abcdefghijk","k":"s","t":"T","d":"D","f":["Main"],"s":"YouTube","c":"someone"}""",
            json,
        )
        val fields = SharedLink::class.java.declaredFields.map { it.name }.filterNot { it.startsWith("$") }.toSet()
        val written = setOf("url", "title", "description", "category", "folders", "siteName", "creator")
        val keptBack = setOf("price", "imageUrl")
        assertEquals("Decide whether the new field may be sent", written + keptBack, fields)
    }

    @Test
    fun aHandleIsOnlySentWhenTheReaderWouldNameTheSamePerson() {
        val video = link(url = "https://www.youtube.com/watch?v=abcdefghijk", category = LinkCategory.SOCIAL)
        assertEquals("someone", roundTrip(video.copy(creator = SharedCreator("youtube", "someone"))).creator?.handle)
        for (wrong in listOf(
            SharedCreator("instagram", "someone"), // would come back as a YouTube handle
            SharedCreator("youtube", "c".repeat(61)), // would be cut to another handle
            SharedCreator("youtube", "né"),
        )) assertNull(roundTrip(video.copy(creator = wrong)).creator)
        assertNull(roundTrip(link(creator = SharedCreator("youtube", "someone"))).creator)
    }

    @Test
    fun ownLinksThatCannotBeSentGiveNull() {
        for (url in listOf(
            "javascript:alert(1)", "file:///x", "https://a@b.example/", "https://example.com/#ç", "", "https://example.com/" + "a".repeat(2_029),
        )) assertNull(url.take(40), codec.encode(link(url = url)))
        // Hindi addresses are sent in their ASCII form, which opens the same page.
        assertEquals("https://hi.example.org/%E0%A4%95", roundTrip(link(url = "https://hi.example.org/क")).url)
    }
}
