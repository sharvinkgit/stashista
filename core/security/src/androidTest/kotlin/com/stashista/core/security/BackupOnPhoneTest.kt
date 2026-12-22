package com.stashista.core.security

import android.content.ContentValues
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.stashista.core.model.BackupContent
import com.stashista.core.model.BackupError
import com.stashista.core.model.BackupResult
import com.stashista.core.model.DataCounts
import com.stashista.core.model.fake.FakeSettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.InputStream
import java.io.OutputStream
import java.util.Random

/** Another app's real content:// file, the real ANDROID_ID and the phone's own cryptography. Reports the times. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29) // MediaStore.Downloads
class BackupOnPhoneTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private class Content(val bytes: ByteArray) : BackupContent {
        var imported: ByteArray? = null
        override suspend fun write(out: OutputStream) = DataCounts(1).also { out.write(bytes) }
        override suspend fun count(input: InputStream) = DataCounts(input.readBytes().size)
        override suspend fun read(input: InputStream) = DataCounts(1).also { imported = input.readBytes() }
        override suspend fun replace(input: InputStream) = error("not used")
    }

    @Test
    fun roundTripThroughAFileOfAnotherApp() = runBlocking {
        val content = Content(ByteArray(3_000_000).also { Random(1).nextBytes(it) })
        val service = FileBackupService(context, content, FakeSettingsRepository()) {}
        val name = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "linknest-test.bin") }
        val address = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, name)!!.toString()
        val times = StringBuilder()
        suspend fun <T> timed(what: String, block: suspend () -> BackupResult<T>): T {
            val start = System.nanoTime()
            val result = block()
            times.append("$what ${(System.nanoTime() - start) / 1_000_000} ms; ")
            return (result as BackupResult.Ok).value
        }
        timed("export") { service.export(address, "correct horse 42".toCharArray()) }
        val token = timed("check") { service.check(address) }
        assertEquals(BackupResult.Failed(BackupError.WRONG_PASSWORD), service.preview(token, "correct horse 43".toCharArray()))
        assertEquals(3_000_000, timed("preview") { service.preview(token, "correct horse 42".toCharArray()) }.links)
        timed("import") { service.import(token) }
        assertArrayEquals(content.bytes, content.imported)
        instrumentation.sendStatus(0, Bundle().apply { putString("backup times", times.toString()) })

        // A failed export takes its empty new file with it, and leaves an older backup alone.
        assertEquals(BackupResult.Failed(BackupError.WEAK_PASSWORD), service.export(address, "short".toCharArray()))
        service.check(address).let { assertTrue(it is BackupResult.Ok) }
        val again = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, name)!!
        context.contentResolver.openOutputStream(again)!!.close() // the system file picker makes an empty file too
        assertEquals(BackupResult.Failed(BackupError.WEAK_PASSWORD), service.export(again.toString(), "short".toCharArray()))
        context.contentResolver.query(again, null, null, null, null)!!.use { assertEquals(0, it.count) }
        context.contentResolver.delete(Uri.parse(address), null, null)
        Unit
    }
}
