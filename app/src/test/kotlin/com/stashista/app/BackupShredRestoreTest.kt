package com.stashista.app

import android.app.Application
import android.net.Uri
import android.provider.Settings
import com.stashista.core.data.AppFileKeeper
import com.stashista.core.data.DataShredTarget
import com.stashista.core.data.DeletedKeys
import com.stashista.core.data.SqliteAiKeyRepository
import com.stashista.core.data.SqliteBackupContent
import com.stashista.core.data.SqliteLinkRepository
import com.stashista.core.data.SqliteSettingsRepository
import com.stashista.core.data.StashistaDatabase
import com.stashista.core.model.BackupResult
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkTag
import com.stashista.core.model.Outcome
import com.stashista.core.model.ShredPart
import com.stashista.core.model.ShredResult
import com.stashista.core.model.TagSource
import com.stashista.core.model.fake.FakeSecretStore
import com.stashista.core.security.AndroidShredService
import com.stashista.core.security.FileBackupService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** The parts of three modules together, as `AppContainer` will join them: 5,000 links are backed up, erased and brought back. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class BackupShredRestoreTest {

    @Test
    fun fiveThousandLinksComeBack() = runBlocking(Dispatchers.IO) {
        val app = RuntimeEnvironment.getApplication()
        val file = File(app.filesDir, "chosen.lnb")
        val address = Uri.parse("content://com.example.files/chosen")
        shadowOf(app.contentResolver).registerInputStreamSupplier(address) { file.inputStream() }
        shadowOf(app.contentResolver).registerOutputStreamSupplier(address) { file.outputStream() }
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ANDROID_ID, "0123456789abcdef")

        val job = Job()
        val scope = CoroutineScope(Dispatchers.IO + job)
        val db = StashistaDatabase(app)
        val secrets = FakeSecretStore()
        val files = AppFileKeeper(app)
        val deleted = DeletedKeys()
        val photos = { File(app.filesDir, "photos") }
        val links = SqliteLinkRepository(db, scope, files, deleted)
        val keys = SqliteAiKeyRepository(db, secrets)
        val settings = SqliteSettingsRepository(db, scope)
        var queueStarted = 0
        val backup = FileBackupService(app, SqliteBackupContent(db, secrets, files, photos, deleted), settings) { queueStarted++ }
        val shred = AndroidShredService(app, secrets, listOf(DataShredTarget(db, files, photos, deleted), backup)) { error("not closed here") }

        val password = "correct horse 42"
        val times = StringBuilder()
        suspend fun <T> timed(what: String, block: suspend () -> T): T {
            val start = System.nanoTime()
            return block().also { times.append("$what ${(System.nanoTime() - start) / 1_000_000} ms; ") }
        }
        try {
            links.addNew((1..COUNT).map(::link))
            assertTrue(keys.add("groq", "Mine", "test-key-not-real-0001") is Outcome.Ok)
            val before = links.observeAll().first { it.size == COUNT }.map { it.copy(id = 0) }.toSet()

            assertEquals(COUNT, (timed("export") { backup.export(address.toString(), password.toCharArray()) } as BackupResult.Ok).value.links)
            assertNotNull(settings.settings.first { it?.lastBackupAt != null })
            assertEquals(ShredResult.Done, timed("shred") { shred.shred(setOf(ShredPart.LINKS, ShredPart.API_KEYS)) })
            links.observeAll().first { it.isEmpty() }
            assertTrue(keys.observeAll().first().isEmpty())

            val token = (timed("check") { backup.check(address.toString()) } as BackupResult.Ok).value
            val seen = (timed("preview") { backup.preview(token, password.toCharArray()) } as BackupResult.Ok).value
            assertEquals(COUNT to 1, seen.links to seen.apiKeys)
            assertEquals(BackupResult.Ok(seen), timed("import") { backup.import(token) })
            assertEquals(before, links.observeAll().first { it.size == COUNT }.map { it.copy(id = 0) }.toSet())
            assertEquals(Outcome.Ok("test-key-not-real-0001"), keys.secret(keys.observeAll().first().single().id))
            assertEquals(1, queueStarted)
            println("$COUNT links, file ${file.length() / 1024} KB: $times")
        } finally {
            job.cancelAndJoin()
            db.close()
        }
    }

    private fun link(n: Int): LinkItem {
        val url = "https://shop${n % 200}.example.com/item/$n?color=${n * 7919 % 1000}"
        return LinkItem(
            url = url, canonicalKey = com.stashista.core.model.CanonicalKeys.keyOf(url), title = "Item number $n with a usual title",
            description = "A few words about item $n, ${n * 104729}, as a page would give them.", domain = "shop${n % 200}.example.com",
            category = LinkCategory.PRODUCT, folderPath = "Products/Group ${n % 40}", price = "$n", createdAt = 1_000L + n, updatedAt = 1_000L + n,
            tags = listOf(LinkTag("Gifts/Set ${n % 25}", TagSource.USER, 1_000L + n)),
        )
    }

    private companion object {
        const val COUNT = 5_000
    }
}
