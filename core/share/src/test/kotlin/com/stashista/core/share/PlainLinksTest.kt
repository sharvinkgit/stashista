package com.stashista.core.share

import android.net.Uri
import com.stashista.core.model.PlainError
import com.stashista.core.model.PlainImport
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakePendingRepository
import com.stashista.core.model.fake.FakeSavePipeline
import java.io.ByteArrayInputStream
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PlainLinksTest {
    private val context = RuntimeEnvironment.getApplication()
    private val entries = listOf(
        PlainEntry("https://example.com/a?x=1&y=2", "Tea \"and\" <cake>, chai; चाय", listOf("Food", "To try")),
        PlainEntry("https://example.org/", "=HYPERLINK(\"http://evil.example\")", emptyList()),
    )

    private fun read(text: String) = PlainFormats.read(text.toByteArray())

    private fun fails(expected: PlainError, block: () -> Unit) {
        val error = runCatching(block).exceptionOrNull()
        assertEquals(expected, (error as? PlainReadException)?.error)
    }

    @Test fun bothFormatsComeBackAsTheyWentOut() {
        assertEquals(entries, read(StringBuilder().also { PlainFormats.writeHtml(entries, it) }.toString()))
        assertEquals(entries, read(StringBuilder().also { PlainFormats.writeCsv(entries, it) }.toString()))
    }

    @Test fun noCellStartsLikeAFormula() {
        val bad = listOf("=1", "+1", "-1", "@a", "\ta", "\ra").map { PlainEntry("https://example.com/", it, listOf(it.trim())) }
        val csv = StringBuilder().also { PlainFormats.writeCsv(bad, it) }.toString()
        assertTrue(csv.startsWith("\uFEFF\"name\""))
        "=+-@\t\r".forEach { assertTrue("$it", ",\"$it" !in csv && "\n\"$it" !in csv) }
    }

    @Test fun browserFoldersBecomeTags() {
        val found = read(
            """
            <!DOCTYPE NETSCAPE-Bookmark-file-1>
            <DL><p>
              <DT><H3 PERSONAL_TOOLBAR_FOLDER="true">Bar</H3>
              <DL><p>
                <DT><H3>Recipes</H3>
                <DL><p>
                  <DT><A HREF="https://example.com/dal" ICON="data:image/png;base64,AAAA">Dal &amp; rice</A>
                </DL><p>
                <DT><A HREF='https://example.com/b'>B</A>
              </DL><p>
            </DL>
            """,
        )
        assertEquals(listOf("Recipes"), found[0].tags)
        assertEquals("Dal & rice", found[0].name)
        assertEquals(emptyList<String>(), found[1].tags)
    }

    @Test fun brokenAndHugeFilesEndQuickly() {
        // One missing quote loses one link, not the rest.
        assertEquals("https://b.example/", read("<a href=\"https://a.example>x\n<a href=\"https://b.example/\">b</a>").last().address)
        val start = System.nanoTime()
        listOf(
            "<".repeat(PlainFormats.MAX_BYTES), "<a \"".repeat(1_000_000), "<!--" + "x".repeat(100_000), "<a href=" + "y".repeat(3_000_000),
            "</dl>".repeat(1000) + "<dl>".repeat(100_000), "<a>" + "&#99999999;&".repeat(100_000),
        ).forEach { runCatching { read(it) } }
        read("x".repeat(PlainFormats.MAX_BYTES))
        assertTrue((System.nanoTime() - start) / 1_000_000_000 < 30)
        fails(PlainError.TOO_LARGE) { read("x".repeat(PlainFormats.MAX_BYTES + 1)) }
        fails(PlainError.TOO_LARGE) { read("https://example.com/\n".repeat(PlainFormats.MAX_LINKS + 1)) }
        fails(PlainError.DAMAGED) { read("name,url\n\"open,https://example.com/") }
        // Bytes that are not UTF-8, a UTF-16 table and binary rubbish.
        assertEquals("caf\u00e9", PlainFormats.read("url,name\nhttps://example.com/,caf\u00e9".toByteArray(Charsets.ISO_8859_1))[0].name)
        assertEquals(1, PlainFormats.read("url\nhttps://example.com/".toByteArray(Charsets.UTF_16)).size)
        PlainFormats.read(ByteArray(4096) { it.toByte() })
    }

    @Test fun nothingIsSavedBeforeAddAndOnlyWebAddressesGoThrough() = runTest(UnconfinedTestDispatcher()) {
        val source = Uri.parse("content://other.app/bookmarks")
        shadowOf(context.contentResolver).registerInputStream(
            source,
            ByteArrayInputStream(
                """<DL><DT><H3>Work</H3><DL>
                <DT><A HREF="https://example.com/a">Mine</A>
                <DT><A HREF="https://example.com/a">Again</A>
                <DT><A HREF="javascript:alert(1)">x</A><DT><A HREF="file:///data/data/x">y</A>
                <DT><A HREF=" jAvAsCrIpT:alert(2)">z</A><DT><A HREF="content://x/y">c</A><DT><A HREF="https://me@evil.example/">u</A>
                </DL></DL>""".toByteArray(),
            ),
        )
        val pipeline = FakeSavePipeline()
        val plain = DefaultPlainLinks(context, FakeLinkRepository(), FakePendingRepository(), pipeline, TestScope(testScheduler), UnconfinedTestDispatcher(testScheduler))
        plain.read(source.toString())
        assertEquals(PlainImport.Preview(new = 1, alreadySaved = 1, refused = 5), plain.state.value)
        assertTrue(pipeline.submitted.isEmpty())
        plain.add()
        assertEquals(PlainImport.Done(1, 0, 0), plain.state.value)
        assertEquals("Mine", pipeline.submitted.single().title)
        assertEquals(listOf("Work"), pipeline.submitted.single().extras.tags)
    }
}
