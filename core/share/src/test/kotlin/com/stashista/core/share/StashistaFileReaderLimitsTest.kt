package com.stashista.core.share

import com.stashista.core.model.ImportError
import com.stashista.core.model.ImportError.DAMAGED
import com.stashista.core.model.ImportError.IS_A_BACKUP
import com.stashista.core.model.ImportError.NEWER_VERSION
import com.stashista.core.model.ImportError.NOTHING_USABLE
import com.stashista.core.model.ImportError.NOT_OURS
import com.stashista.core.model.ImportError.TOO_LARGE
import java.io.InputStream
import java.io.OutputStream
import java.util.Base64
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The 25 MB file limit is in [ImportInboxTest]: it bites while copying. */
@RunWith(RobolectricTestRunner::class)
class StashistaFileReaderLimitsTest {

    private val bench = ReadBench()

    private fun json(error: ImportError?, json: String) = assertEquals(json.take(300), error, bench.error(fileOf(json)))

    @Test
    fun everyHeaderByteCounts() {
        val good = fileOf(json(links = GOOD_LINK))
        assertNull(bench.error(good))
        fun with(at: Int, value: Int) = good.copyOf().also { it[at] = value.toByte() }
        for (i in 0..7) assertEquals("byte $i", NOT_OURS, bench.error(with(i, 0x20)))
        assertEquals(NEWER_VERSION, bench.error(with(9, 2)))
        assertEquals(NEWER_VERSION, bench.error(with(8, 0x80)))
        assertEquals(DAMAGED, bench.error(with(9, 0)))
        assertEquals(DAMAGED, bench.error(with(10, 1)))
        assertEquals(DAMAGED, bench.error(with(11, 1)))
        assertEquals(IS_A_BACKUP, bench.error(with(3, 0x42).also { it[4] = 0x4B }))
        assertEquals(NOT_OURS, bench.error(good.copyOf(11)))
        assertEquals(NOT_OURS, bench.error(ByteArray(0)))
    }

    @Test
    fun oneWholeGzipMemberAndNothingAfterIt() {
        val good = fileOf(json(links = GOOD_LINK))
        assertEquals(DAMAGED, bench.error(good + 0))
        assertEquals(DAMAGED, bench.error(good + gzip { }))
        for (cut in 1..8) assertEquals("cut $cut", DAMAGED, bench.error(good.copyOf(good.size - cut)))
        // GZIPInputStream calls itself once per member: this overflows its stack.
        val empty = gzip { }
        val many = ByteArray(empty.size * 200_000) { empty[it % empty.size] }
        assertEquals(DAMAGED, bench.error(HEADER + many))
    }

    @Test
    fun bombsStopEarly() {
        val block = ByteArray(1024 * 1024) { ' '.code.toByte() }
        assertEquals("spaces", TOO_LARGE, bench.error(HEADER + gzip { out -> out.write('{'.code); repeat(100) { out.write(block) } }))
        block.fill('0'.code.toByte())
        for (start in listOf("{\"x\":\"", "{\"x\":", "{\"")) { // a string, a number, a name
            assertEquals(start, TOO_LARGE, bench.error(HEADER + gzip { out -> out.write(start.toByteArray()); repeat(100) { out.write(block) } }))
        }

        var read = 0L
        val endless = object : InputStream() {
            override fun read(): Int = '"'.code.takeIf { read++ == 0L } ?: 'a'.code
        }
        assertThrows(GuardTripped::class.java) { JsonGuardInputStream(endless).copyTo(OutputStream.nullOutputStream()) }
        assertTrue("read $read", read < 1_000_000)
    }

    @Test
    fun stringLimitCountsBytesAndFollowsEscapes() {
        json(null, json(links = GOOD_LINK, more = ""","x":"${"a".repeat(400_000)}""""))
        json(TOO_LARGE, json(links = GOOD_LINK, more = ""","x":"${"a".repeat(400_001)}""""))
        json(TOO_LARGE, json(links = GOOD_LINK, more = ""","x":"${"\\\"".repeat(200_001)}""""))
        json(null, json(links = GOOD_LINK, more = ""","x":"[[[[[[[[[[{{\\\\""""))
    }

    @Test
    fun depthAndNames() {
        fun nested(levels: Int) = json(links = GOOD_LINK, more = ""","x":${"[".repeat(levels)}${"]".repeat(levels)}""")
        json(null, nested(7))
        json(DAMAGED, nested(8))
        json(DAMAGED, json(links = GOOD_LINK, more = (1..40).joinToString("") { ",\"x$it\":1" }))
    }

    @Test
    fun counts() {
        fun links(n: Int, link: String = GOOD_LINK) = List(n) { link }.joinToString(",")
        val full = bench.ok(fileOf(json(links = links(20_000))))
        assertEquals(20_000, full.linkCount)
        runBlocking { full.discard() }
        json(TOO_LARGE, json(links = links(20_001)))
        json(TOO_LARGE, json(links = links(20_001, """{"u":"ftp://a.example","k":"w"}"""))) // skipped ones count too

        fun folders(n: Int) = (0 until n).joinToString(",") { """{"n":"f$it","p":-1}""" }
        json(null, json(folders(5_000)))
        json(TOO_LARGE, json(folders(5_001)))
    }

    @Test
    fun aSmallFileCannotGrowWhenItsFolderPathsAreWrittenOut() {
        val deep = (0 until 9).joinToString(",") { """{"n":"${"a".repeat(60)}","p":${it - 1}}""" } +
            (0 until 20).joinToString("") { """,{"n":"b$it","p":8}""" }
        val link = """{"u":"https://a.example/1","k":"w","f":[${(9 until 29).joinToString(",")}]}"""
        json(null, json(deep, List(1_000) { link }.joinToString(",")))
        json(TOO_LARGE, json(deep, List(2_000) { link }.joinToString(",")))
    }

    @Test
    fun folderRules() {
        fun chain(n: Int) = (0 until n).joinToString(",") { """{"n":"f","p":${it - 1}}""" }
        json(null, json(chain(10)))
        json(DAMAGED, json(chain(11)))
        json(DAMAGED, json("""{"n":"a","p":0}""")) // its own parent
        json(DAMAGED, json("""{"n":"a","p":-2}"""))
        json(DAMAGED, json("""{"n":"a","p":"-1"}"""))
        json(DAMAGED, json("""{"n":"../../databases","p":-1}"""))
        json(DAMAGED, json("""{"n":"\u202e","p":-1}"""))
        json(DAMAGED, json("""{"n":"A","p":-1},{"n":"a","p":-1}"""))
        val two = """{"n":"a","p":-1},{"n":"b","p":0}"""
        fun link(f: String) = json(two, """{"u":"https://a.example/1","k":"w","f":[$f]}""")
        json(null, link("0,1"))
        json(DAMAGED, link("2"))
        json(DAMAGED, link("-1"))
        json(DAMAGED, link(List(21) { "0" }.joinToString(",")))
    }

    @Test
    fun structureErrorsRefuseTheFile() {
        val good = json(links = GOOD_LINK)
        for (bad in listOf(
            "$good{}", "[$good]", "", "null", good.replace("\"kind\":\"profile\",", ""), good.replace("profile", "backup"),
            good.replace("abab", "ABAB"), good.replace("2026-12-15", "2026-02-30"), good.replace("2026-12-15", "today"),
            good.replace("\"asha\"", "\" \""), good.replace("\"asha\"", "7"), good.replace("Skincare", ""),
            good.replace("\"owner\"", "\"kind\""), good.replace("\"folders\":[],", ""), good.replace("\"u\":", "\"k\":"),
            """{"kind":"library","id":"${"ab".repeat(16)}","owner":"asha","date":"2026-12-15","links":[],"folders":[]}""",
        )) json(DAMAGED, bad)
        val noLinks = bench.ok(fileOf("""{"kind":"library","id":"${"ab".repeat(16)}","owner":"asha","date":"2026-12-15","folders":[{"n":"a","p":-1}]}"""))
        runBlocking { assertEquals(0, noLinks.links().toList().size); noLinks.discard() }
        json(NOTHING_USABLE, json())
        json(NOTHING_USABLE, json(links = """{"u":"intent://x","k":"w"}"""))
        assertEquals("not UTF-8", DAMAGED, bench.error(HEADER + gzip { it.write(good.toByteArray(Charsets.ISO_8859_1) + 0xFF.toByte()) }))
    }

    @Test
    fun badValuesAreDroppedAndBadLinksSkipped() = runBlocking {
        val bad = listOf("javascript:alert(1)", "intent://x#Intent;end", "file:///data/x", "https://a@b.example/", "tel:123", "https://a.example/" + "a".repeat(2_048))
            .joinToString(",") { """{"u":"$it","k":"w"}""" } + """,{"k":"w"},{"u":"https://a.example/","k":"x"}"""
        val odd = """{"u":"https://a.example/2","k":"p","t":"a\u202eb","price":{"now":"1000000001"},"by":{"site":"Instagram","handle":"a"},"img":"file:///x"}"""
        val price = """{"u":"https://a.example/3","k":"p","price":{"now":"499.00","was":"799","cur":"INR","sold":true,"approx":false},"by":{"site":"instagram","handle":"a.b"}}"""
        val staged = bench.ok(fileOf(json(links = "$bad,$odd,$price")))
        assertEquals(8, staged.skipped)
        assertEquals(2, staged.linkCount)
        val links = staged.links().toList()
        assertEquals("ab", links[0].title)
        assertEquals(listOf(null, null, null), listOf(links[0].price, links[0].creator, links[0].imageUrl))
        assertEquals("499.00", links[1].price?.now)
        assertEquals("a.b", links[1].creator?.handle)
        assertEquals(links[0], staged.links().first())
        staged.discard()
    }

    @Test
    fun onlyASmallJpegIsKept() {
        fun photo(bytes: ByteArray): ByteArray? =
            bench.ok(fileOf(json(links = GOOD_LINK, more = ""","photo":"${Base64.getEncoder().encodeToString(bytes)}""""))).profile.photoJpeg
        val good = jpeg(512)
        assertArrayEquals(good, photo(good))
        assertNull("too wide", photo(jpeg(1_025)))
        assertNull("not a picture", photo(byteArrayOf(-1, -40, -1, 0, 0)))
        assertNull("PNG", photo(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)))
        assertNull(bench.ok(fileOf(json(links = GOOD_LINK, more = ""","photo":"%%%""""))).profile.photoJpeg)
    }
}
