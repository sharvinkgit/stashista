package com.stashista.core.share

import android.app.Application
import android.net.Uri
import com.stashista.core.model.Decoded
import com.stashista.core.model.FolderNode
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.ImportError
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.SourceInfo
import com.stashista.core.model.StagedImport
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ImportInboxTest {

    private val app: Application = RuntimeEnvironment.getApplication()
    private val dir = File(app.cacheDir, "import")
    private var now = 0L
    private val inbox = DefaultImportInbox(app, DefaultStashistaFileReader { dir }, { dir }) { now }
    private val good = fileOf(json("""{"n":"A","p":-1},{"n":"B","p":0},{"n":"C","p":-1}""", """{"u":"https://a.example/1","k":"w","f":[1,0]},$GOOD_LINK"""))

    private fun serve(address: String, input: InputStream) = shadowOf(app.contentResolver).registerInputStream(Uri.parse(address), input)
    private fun staging() = dir.list().orEmpty().toList()

    private suspend fun open(): StagedImport {
        serve("content://chat.app/f", good.inputStream())
        return (inbox.open("content://chat.app/f") as Decoded.Ok).value
    }

    @Test
    fun onlyFilesOfOtherAppsAreOpened() = runBlocking {
        for (bad in listOf(
            "content://${app.packageName}.files/out/x", "content://0@${app.packageName}.files/out/x", "content://${app.packageName}/x",
            "file:///data/x", "http://a.example/x", "content:///x", "", "x",
        )) {
            serve(bad, good.inputStream())
            assertEquals(bad, Decoded.Failed(ImportError.NOT_OURS), inbox.open(bad))
        }
    }

    @Test
    fun aFileOver25MbIsRefusedWhileCopying() = runBlocking {
        var given = 0L
        serve("content://chat.app/endless", object : InputStream() {
            override fun read(): Int = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int = len.also { given += it }
        })
        assertEquals(Decoded.Failed(ImportError.TOO_LARGE), inbox.open("content://chat.app/endless"))
        assertTrue(given <= 25L * 1024 * 1024 + 64 * 1024)
        assertEquals(emptyList<String>(), staging())
    }

    @Test
    fun stagingIsEmptyAfterDiscardFailureAndCancel() = runBlocking {
        val staged = open()
        assertEquals(listOf("${staged.token}.db"), staging())
        assertEquals(staged, inbox.find(staged.token))
        staged.discard()
        staged.discard()
        assertNull(inbox.find(staged.token))
        assertThrows(IOException::class.java) { runBlocking { staged.links().toList() } } // never an empty snapshot by mistake
        assertEquals(emptyList<String>(), staging())

        serve("content://chat.app/bad", good.copyOf(good.size - 20).inputStream())
        assertEquals(Decoded.Failed(ImportError.DAMAGED), inbox.open("content://chat.app/bad"))
        assertEquals(Decoded.Failed(ImportError.DAMAGED), inbox.open("content://chat.app/bad-app-throws"))
        assertEquals(emptyList<String>(), staging())

        // Cancelled while copying, then while parsing.
        for (inCopy in listOf(true, false)) {
            lateinit var job: Job
            val cancelling = object : InputStream() {
                private val bytes = fileOf(json(links = List(5_000) { GOOD_LINK }.joinToString(",") { it.replace("/1", "/" + it.hashCode()) })).inputStream()
                override fun read(): Int = bytes.read()
                override fun read(b: ByteArray, off: Int, len: Int): Int = bytes.read(b, off, minOf(len, 100)).also { if (bytes.available() < 400) job.cancel() }
            }
            job = launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) {
                if (inCopy) {
                    serve("content://chat.app/cancel", cancelling)
                    inbox.open("content://chat.app/cancel")
                } else {
                    DefaultStashistaFileReader { dir }.read(cancelling)
                }
            }
            job.join()
            assertTrue(job.isCancelled)
            assertEquals("inCopy $inCopy", emptyList<String>(), staging())
        }
    }

    @Test
    fun leftoversOfACrashAndOldPreviewsGo() = runBlocking {
        dir.mkdirs()
        File(dir, "crashed.db").writeText("x")
        val first = open()
        assertEquals("the crashed one is gone", listOf("${first.token}.db"), staging())
        inbox.deleteLeftovers() // the start of the app may come later: the open one stays
        assertNotNull(inbox.find(first.token))

        val next = List(3) { open() }
        assertNull("at most three", inbox.find(first.token))
        now += 61 * 60_000
        val last = open()
        assertTrue(next.all { inbox.find(it.token) == null })
        assertEquals(listOf("${last.token}.db"), staging())
    }

    @Test
    fun thePreviewIsReadOnlyAndEndsWithTheImport() = runBlocking {
        val staged = open()
        val source = previewSource(inbox, staged.token)
        assertEquals(setOf(SourceAbility.COPY_OUT), source.abilities)
        assertEquals(SourceInfo("Skincare", "asha", null, null), source.observeInfo().first())
        fun node(path: String, direct: Int, total: Int) = FolderNode(path, FolderOrigin.AUTO, direct, total)
        assertEquals(listOf(node("A", 1, 1), node("A/B", 1, 1), node("C", 0, 0)), source.observeTree().first().nodes)
        assertEquals(listOf(-1L, -2L), source.observeLinks(null).first().map { it.id })
        assertEquals(listOf(-1L), source.observeLinks("a").first().map { it.id })
        staged.discard()
        assertNull(source.observeInfo().first())
        assertEquals(emptyList<Any>(), source.observeLinks(null).first())
        assertNull(previewSource(inbox, "unknown").observeInfo().first())
    }
}
