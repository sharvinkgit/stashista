package com.stashista.core.share

import com.stashista.core.model.Decoded
import com.stashista.core.model.ImportError
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SharedCreator
import com.stashista.core.model.UrlSafety
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Seed 42, so a failure can be repeated. */
@RunWith(RobolectricTestRunner::class)
class LinkPayloadFuzzTest {

    private val codec = DefaultLinkPayloadCodec()
    private val random = Random(42)
    private val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private val valid: List<String> = List(50) { i ->
        codec.encode(
            link(
                url = "https://www.instagram.com/p/" + random.letters(1 + i * 10),
                title = "Title $i 😀 " + random.letters(i),
                description = random.letters(i * 5),
                category = LinkCategory.entries[i % LinkCategory.entries.size],
                folders = listOf("Food/Level $i/क"),
                siteName = "Instagram",
                creator = SharedCreator("instagram", "user.$i"),
            ),
        )!!
    }

    /** Checks the promise of decode: no throw, quick, and an accepted link is safe and within its limits. */
    private fun check(payload: String): Boolean {
        fun millis(): Long {
            val start = System.nanoTime()
            codec.decode(payload)
            return (System.nanoTime() - start) / 1_000_000
        }
        // One slow run can be the machine; the same input slow three times is the input.
        assertTrue("slow: $payload", (1..3).any { millis() <= 50 })
        val link = (codec.decode(payload) as? Decoded.Ok)?.value ?: return false
        assertNotNull(payload, UrlSafety.parse(link.url))
        assertTrue(link.title.codePointCount(0, link.title.length) <= 200)
        assertTrue(link.description.codePointCount(0, link.description.length) <= 300)
        assertTrue(link.folders.size <= 1 && link.folders.all { it.split('/').size <= 10 && !it.startsWith("/") && "//" !in it })
        return true
    }

    private fun flip(text: ByteArray) = text.copyOf().also {
        repeat(1 + random.nextInt(3)) { _ ->
            val at = random.nextInt(it.size)
            it[at] = (it[at].toInt() xor (1 shl random.nextInt(8))).toByte()
        }
    }

    @Test
    fun twentyThousandMutationsNeverBreakTheReader() {
        valid.forEach { assertTrue(check(it)) }
        // A chat app may cut a link anywhere, and what is left may happen to end in "z".
        for (end in 0..valid[0].length - 2) for (cut in listOf(valid[0].take(end), valid[0].take(end) + "z")) {
            assertEquals(failed(ImportError.DAMAGED), codec.decode(cut))
        }
        val jsons = valid.map { jsonOf(it).toByteArray() }
        val pieces = listOf("{", "}", "[", "]", "\"", ",", ":", "\\u", "\\", "null", "1e999", "\"u\":", "javascript:", "\u0000", "\u202E", "/", "@")
        var readable = 0
        repeat(20_000) { i ->
            val source = valid[random.nextInt(valid.size)]
            val json = jsons[random.nextInt(jsons.size)]
            val payload = when (i % 6) {
                0 -> flip(source.toByteArray()).toString(Charsets.ISO_8859_1)
                1 -> StringBuilder(source).insert(random.nextInt(source.length + 1), random.nextInt(0x3000).toChar()).toString()
                2 -> "1" + String(CharArray(random.nextInt(1_498) + 1) { alphabet[random.nextInt(alphabet.length)] }) + "z"
                3 -> wrap(flip(zlib(json)))
                // With a good checksum, so the text and JSON checks are reached too.
                4 -> payloadOf(flip(json))
                else -> {
                    val at = random.nextInt(json.size)
                    payloadOf(json.copyOf(at) + pieces[random.nextInt(pieces.size)].toByteArray() + json.drop(at).toByteArray())
                }
            }
            if (check(payload)) readable++
        }
        assertTrue("only $readable reached the field checks", readable > 500)
    }
}
