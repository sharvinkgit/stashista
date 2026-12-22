package com.stashista.core.security

import com.stashista.core.model.BackupContent
import com.stashista.core.model.BackupError
import com.stashista.core.model.BackupResult
import com.stashista.core.model.DataCounts
import com.stashista.core.model.fake.FakeSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Random

private const val PASSWORD = "correct horse 42"
private const val DEVICE = "0123456789abcdef"

/** The attacks and faults of SECURITY_PLAN 5 against the real format and cryptography, with made-up content. */
class BackupServiceTest {
    @get:Rule
    val temp = TemporaryFolder()

    /** Holds bytes; "imports" them only when the whole stream was good, as the real transaction does. */
    private class Content(var bytes: ByteArray) : BackupContent {
        var imported: ByteArray? = null
        var writing: (OutputStream) -> Unit = { it.write(bytes) }

        override suspend fun write(out: OutputStream): DataCounts = DataCounts(links = 3).also { writing(out) }
        override suspend fun count(input: InputStream) = DataCounts(links = input.readBytes().size)
        override suspend fun read(input: InputStream): DataCounts {
            imported = input.readBytes()
            return DataCounts(links = 3)
        }
        override suspend fun replace(input: InputStream) = error("not used")
    }

    /** Addresses are file names in [dir]. */
    private class Files(val dir: File) : BackupFiles {
        var wrap: (OutputStream) -> OutputStream = { it }
        var refuses = false
        override fun read(address: String): InputStream = File(dir, address).inputStream()
        override fun write(address: String): OutputStream = if (refuses) throw SecurityException() else wrap(File(dir, address).outputStream())
        override fun delete(address: String) = check(File(dir, address).delete())
    }

    private val chosen by lazy { temp.newFolder("chosen") }
    private val work by lazy { File(temp.root, "work") }
    private val content = Content(noise(200_000)) // four pieces
    private val files by lazy { Files(chosen) }
    private val settings = FakeSettingsRepository()
    private var importedCalls = 0

    private fun noise(size: Int) = ByteArray(size).also { Random(7).nextBytes(it) }
    private fun service(device: String? = DEVICE) =
        FileBackupService(files, { work }, { device }, content, settings, { importedCalls++ }, Dispatchers.IO) { 1_234 }

    private fun <T> BackupResult<T>.ok(): T = (this as BackupResult.Ok).value
    private fun failed(error: BackupError) = BackupResult.Failed(error)
    private fun file(name: String) = File(chosen, name)
    private suspend fun export(name: String = "a") = service().export(name, PASSWORD.toCharArray()).ok()

    /** [bytes] with a right SHA-256 at the end: what someone who changes a file on purpose would make. */
    private fun resealed(bytes: ByteArray): ByteArray {
        val body = bytes.copyOf(bytes.size - 32)
        return body + MessageDigest.getInstance("SHA-256").digest(body)
    }

    private suspend fun open(bytes: ByteArray, password: String = PASSWORD, device: String = DEVICE): BackupResult<DataCounts> {
        file("x").writeBytes(bytes)
        val service = service(device)
        val token = when (val c = service.check("x")) {
            is BackupResult.Ok -> c.value
            is BackupResult.Failed -> return c
        }
        val seen = service.preview(token, password.toCharArray())
        return if (seen is BackupResult.Ok) service.import(token) else seen
    }

    @Test
    fun roundTrip_wrongPasswordCanBeTriedAgain_andNothingStaysBehind() = runBlocking {
        file("a").writeText("") // the system picker makes an empty file first
        val password = PASSWORD.toCharArray()
        assertEquals(DataCounts(links = 3), service().export("a", password).ok())
        assertTrue("password wiped", password.all { it == '\u0000' })
        assertEquals(1_234L, settings.settings.value!!.lastBackupAt)

        val service = service()
        val token = service.check("a").ok()
        assertEquals(failed(BackupError.STORAGE), service.import(token)) // not before a preview
        assertEquals(failed(BackupError.WRONG_PASSWORD), service.preview(token, "correct horse 43".toCharArray()))
        assertEquals(failed(BackupError.STORAGE), service.import(token))
        assertEquals(200_000, service.preview(token, PASSWORD.toCharArray()).ok().links)
        assertNull(content.imported)
        file("a").writeText("changed after the check") // only the copy that was checked is used
        assertEquals(DataCounts(links = 3), service.import(token).ok())
        assertArrayEquals(content.bytes, content.imported)
        assertEquals(1, importedCalls)
        assertFalse(work.exists())
        assertEquals(failed(BackupError.STORAGE), service.import(token))
    }

    @Test
    fun anotherPhoneIsToldBeforeThePassword() = runBlocking {
        export()
        file("x").writeBytes(file("a").readBytes())
        assertEquals(failed(BackupError.OTHER_PHONE), service("0123456789abcdee").check("x"))
        assertEquals(failed(BackupError.NO_DEVICE_ID), service(null).check("x"))
        assertFalse(work.exists())
        // Someone who puts the check value of their own phone into the file still has another key.
        val mine = BackupLayout.newHeader("0123456789abcdee")
        val forged = file("a").readBytes().also { mine.copyInto(it, 30, 30, 50) }
        assertEquals(failed(BackupError.WRONG_PASSWORD), open(resealed(forged), device = "0123456789abcdee"))
        assertNull(content.imported)
    }

    @Test
    fun aDamagedOrForgedFileChangesNothing() = runBlocking {
        export()
        val good = file("a").readBytes()
        val piece = 65_536 + 16
        assertEquals("four pieces", 4, (good.size - 96 + piece - 1) / piece)
        fun flip(at: Int) = good.copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }
        fun pieceAt(i: Int) = good.copyOfRange(64 + i * piece, minOf(64 + (i + 1) * piece, good.size - 32))

        for (at in 0 until 64) {
            val expected = if (at < 8) BackupError.NOT_A_BACKUP else if (at < 10) BackupError.NEWER_VERSION else BackupError.DAMAGED
            assertEquals("header byte $at", failed(expected), open(flip(at)))
        }
        for (cut in listOf(9, 64, 111, good.size - 33, good.size - 1)) assertEquals("cut at $cut", failed(BackupError.DAMAGED), open(good.copyOf(cut)))
        assertEquals(failed(BackupError.NOT_A_BACKUP), open(ByteArray(0)))
        assertEquals(failed(BackupError.NOT_A_BACKUP), open("""{"app":"LinkVault","links":[]}""".toByteArray())) // the open JSON of v1.2
        assertEquals(failed(BackupError.DAMAGED), open(flip(100)))
        assertEquals(failed(BackupError.DAMAGED), open(flip(good.size - 1)))

        // On purpose, with the sum made right again. The header is bound to every piece, so any change there fails the first one.
        for (at in listOf(14, 50, 56)) assertEquals("sealed byte $at", failed(BackupError.WRONG_PASSWORD), open(resealed(flip(at))))
        for (at in listOf(10, 57, 63)) assertEquals("sealed byte $at", failed(BackupError.DAMAGED), open(resealed(flip(at))))
        val start = good.copyOf(64)
        val sum = ByteArray(32)
        val attacks = mapOf(
            "changed" to flip(64 + piece + 5),
            "swapped" to start + pieceAt(0) + pieceAt(2) + pieceAt(1) + pieceAt(3) + sum,
            "last piece missing" to start + pieceAt(0) + pieceAt(1) + pieceAt(2) + sum,
            "middle piece missing" to start + pieceAt(0) + pieceAt(1) + pieceAt(3) + sum,
            "added after the end" to start + pieceAt(0) + pieceAt(1) + pieceAt(2) + pieceAt(3) + pieceAt(3) + sum,
        )
        for ((name, bytes) in attacks) assertEquals(name, failed(BackupError.DAMAGED), open(resealed(bytes)))
        assertNull(content.imported)
        assertEquals(0, importedCalls)
        assertEquals("the untouched file still opens", DataCounts(links = 3), open(good).ok())
    }

    @Test
    fun aFaultWhileSavingIsNeverDone_andAnOlderBackupIsNotLostWithoutNeed() = runBlocking {
        val old = "older backup"
        suspend fun fails(expected: BackupError, before: String, after: String?, password: String = PASSWORD) {
            file("a").writeText(before)
            assertEquals(failed(expected), service().export("a", password.toCharArray()))
            assertEquals(after, file("a").takeIf { it.exists() }?.readText())
            assertNull(settings.settings.value!!.lastBackupAt)
            assertTrue(work.list().orEmpty().isEmpty())
        }
        fails(BackupError.WEAK_PASSWORD, old, old, "Password123")
        fails(BackupError.WEAK_PASSWORD, "", null, "short")
        content.writing = { it.write(1); throw IOException("database") } // nothing sent to the file yet
        fails(BackupError.STORAGE, old, old)
        fails(BackupError.STORAGE, "", null)
        content.writing = { it.write(content.bytes); throw IOException("database") } // in the middle of the file
        fails(BackupError.STORAGE, old, null)
        content.writing = { it.write(content.bytes) }
        files.refuses = true // the other app does not let us write: its file is as it was
        fails(BackupError.STORAGE, old, old)
        files.refuses = false
        files.wrap = { out -> object : FilterOutputStream(out) { override fun write(b: ByteArray, o: Int, n: Int) = throw IOException("full") } }
        fails(BackupError.STORAGE, old, null)
        // The other app says every byte was stored, but one is missing or wrong: found by reading the file back.
        files.wrap = { out ->
            object : FilterOutputStream(out) {
                var n = 0
                override fun write(b: Int) { if (n++ != 70_000) out.write(b) }
            }
        }
        fails(BackupError.STORAGE, old, null)
    }

    @Test
    fun theFileShowsNeitherThePhoneNorThatTwoBackupsBelongTogether_andNoPlainTextReachesTheDisk() = runBlocking {
        val marker = "https://private.example/diary"
        content.bytes = marker.repeat(20_000).toByteArray()
        val onDisk = ByteArrayOutputStream()
        content.writing = { out ->
            out.write(content.bytes)
            temp.root.walk().filter { it.isFile }.forEach { onDisk.write(it.readBytes()) }
        }
        export("a")
        export("b")
        val service = service()
        service.preview(service.check("a").ok(), PASSWORD.toCharArray()).ok()
        temp.root.walk().filter { it.isFile }.forEach { onDisk.write(it.readBytes()) }
        val seen = onDisk.toString("ISO-8859-1")
        for (secret in listOf(marker, DEVICE, PASSWORD)) assertFalse(secret, seen.contains(secret))
        val (a, b) = file("a").readBytes() to file("b").readBytes()
        for ((from, to) in listOf(14 to 30, 30 to 46, 46 to 50, 50 to 57)) {
            assertNotEquals("bytes $from to $to", a.copyOfRange(from, to).toList(), b.copyOfRange(from, to).toList())
        }
        service.discard(service.check("a").ok())
        assertFalse(work.exists())
    }

    @Test
    fun memoryStaysSmallWith200Megabytes() = runBlocking {
        val block = noise(1 shl 20)
        fun used(): Long = Runtime.getRuntime().let { System.gc(); it.totalMemory() - it.freeMemory() }
        val before = used()
        var most = 0L
        content.writing = { out -> repeat(200) { i -> out.write(block); if (i == 199) most = maxOf(most, used() - before) } }
        export()
        assertTrue(file("a").length() > 200L shl 20)
        val service = FileBackupService(files, { work }, { DEVICE }, object : BackupContent by content {
            override suspend fun count(input: InputStream): DataCounts {
                val buffer = ByteArray(1 shl 16)
                var total = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > 199L shl 20 && total - n <= 199L shl 20) most = maxOf(most, used() - before)
                }
                return DataCounts(links = (total shr 20).toInt())
            }
        }, settings, {}, Dispatchers.IO) { 0 }
        assertEquals(200, service.preview(service.check("a").ok(), PASSWORD.toCharArray()).ok().links)
        assertTrue("used ${most shr 20} MB more", most < 32L shl 20)
    }

    @Test
    fun aFileOverTheLimitIsRefusedWhileReading() = runBlocking {
        val start = BackupLayout.newHeader(DEVICE)
        var given = 0L
        val endless = object : BackupFiles by files {
            override fun read(address: String): InputStream = java.io.SequenceInputStream(
                ByteArrayInputStream(start),
                object : InputStream() {
                    override fun read(): Int = 0
                    override fun read(b: ByteArray, off: Int, len: Int): Int = len.also { given += it }
                },
            )
        }
        val service = FileBackupService(endless, { work }, { DEVICE }, content, settings, {}, Dispatchers.IO) { 0 }
        assertEquals(failed(BackupError.TOO_LARGE), service.check("x"))
        assertTrue(given < BackupLayout.MAX_FILE + (1 shl 20))
        assertTrue(work.list().orEmpty().isEmpty())
    }
}
