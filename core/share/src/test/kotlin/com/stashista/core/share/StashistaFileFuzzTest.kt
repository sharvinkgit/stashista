package com.stashista.core.share

import com.stashista.core.model.Decoded
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SharedCreator
import com.stashista.core.model.SharedPrice
import com.stashista.core.model.StagedImport
import com.stashista.core.model.UrlSafety
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Seed 7, so a failure can be repeated. [ReadBench] checks that a refused file leaves nothing behind. */
@RunWith(RobolectricTestRunner::class)
class StashistaFileFuzzTest {

    private val bench = ReadBench()
    private val retry = ReadBench()
    private val random = Random(7)

    private val valid = List(5) { i ->
        val folders = List(i * 3) { "Folder ${it % 4}/क$it" }
        written(profile(), folders, List(1 + i * 10) { n ->
            link("https://a.example/" + random.letters(20), "Title 😀 $n", random.letters(n * 5), LinkCategory.entries[n % 3], folders.take(n % 5), "Site", SharedCreator("instagram", "u.$n"))
                .copy(price = SharedPrice("${n + 1}.50", null, "₹", sold = n % 2 == 0, approx = false), imageUrl = "https://a.example/$n.jpg")
        })
    }

    /** True if the file was still accepted; then every link in it is safe. */
    private fun check(file: ByteArray): Boolean {
        fun slow(read: () -> Unit): Boolean {
            val start = System.nanoTime()
            read()
            return System.nanoTime() - start > 2_000_000_000
        }
        lateinit var result: Decoded<StagedImport>
        // One slow run can be the machine; the same input slow three times is the input.
        val slowOnce = slow { result = bench.read(file) }
        assertTrue("slow", !slowOnce || (1..2).any { !slow { retry.error(file) } })
        val staged = (result as? Decoded.Ok)?.value ?: return false
        runBlocking {
            staged.links().collect { assertNotNull(UrlSafety.parse(it.url)) }
            staged.discard()
        }
        assertTrue(bench.dir.list()!!.isEmpty())
        return true
    }

    @Test
    fun brokenFilesNeverThrow() {
        assertTrue(valid.all(::check))
        for (file in valid) for (cut in 0 until file.size step 97) assertTrue("cut at $cut", !check(file.copyOf(cut)))

        val junk = listOf("[".repeat(20), "\"u\":\"x\",", "9".repeat(5_000), "1e999999999", "{}", "null", "\"", "\\", "\u0000", ",", "-", "\\ud800")
        repeat(5_000) { i ->
            val file = valid[i % valid.size]
            check(
                if (i % 2 == 0) {
                    file.copyOf().also { bytes -> repeat(1 + random.nextInt(3)) { val at = 12 + random.nextInt(bytes.size - 12); bytes[at] = (bytes[at].toInt() xor (1 shl random.nextInt(8))).toByte() } }
                } else {
                    val json = jsonIn(file)
                    val at = random.nextInt(json.length)
                    fileOf(json.substring(0, at) + junk[random.nextInt(junk.size)] + json.substring(minOf(json.length, at + random.nextInt(4))))
                },
            )
        }
    }
}
