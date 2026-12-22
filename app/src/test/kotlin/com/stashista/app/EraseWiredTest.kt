package com.stashista.app

import android.app.Application
import androidx.work.Configuration
import androidx.work.WorkManager
import com.stashista.core.data.AppFileKeeper
import com.stashista.core.data.SqliteLinkRepository
import com.stashista.core.data.SqlitePendingRepository
import com.stashista.core.data.StashistaDatabase
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.SaveSource
import com.stashista.core.model.SecretPurpose
import com.stashista.core.model.SecretStore
import com.stashista.core.model.ShredPart
import com.stashista.core.model.ShredPart.API_KEYS
import com.stashista.core.model.ShredPart.HISTORY
import com.stashista.core.model.ShredPart.IMAGE_CACHE
import com.stashista.core.model.ShredPart.LINKS
import com.stashista.core.model.ShredPart.PERSONAL_DETAILS
import com.stashista.core.model.ShredPart.PROFILES
import com.stashista.core.model.ShredResult
import com.stashista.core.model.fake.FakeSecretStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config as RobolectricConfig
import java.io.File

/** The real erase in the real container (SECURITY_PLAN 6.4). */
@RunWith(RobolectricTestRunner::class)
@RobolectricConfig(application = Application::class)
class EraseWiredTest {
    private val app = RuntimeEnvironment.getApplication()
    private val marker = File(app.noBackupFilesDir, "shred.pending")

    /** Robolectric does not run the library's own start-up. */
    @Before fun workManager() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().build())
    }

    private fun container() = AppContainer(app, secretStore = FakeSecretStore(), closeApp = { error("not closed here") })

    /** A part has several owners, so the shred itself cannot notice that one is missing. */
    @Test fun everyOwnerOfDataIsAsked() {
        val rows = setOf(LINKS, PROFILES, API_KEYS, PERSONAL_DETAILS, HISTORY)
        assertEquals(
            listOf(
                "DataShredTarget" to rows, // first: the write gate closes before the jobs stop, and opens before they start
                "FileBackupService" to rows,
                "PictureShredTarget" to setOf(IMAGE_CACHE, LINKS),
                "FolderShredTarget" to setOf(LINKS, PROFILES),
                "FolderShredTarget" to setOf(PROFILES),
                "WebShredTarget" to setOf(HISTORY),
                "WorkShredTarget" to setOf(LINKS, PROFILES),
            ),
            container().shredTargets.map { it::class.simpleName to it.parts },
        )
    }

    @Test fun filesOfEveryOwnerGo(): Unit = runBlocking(Dispatchers.Default) {
        val container = container().also { it.start() }
        container.services.settings.settings.first { it != null } // the start is over
        val files = listOf(
            "cache/share_out/x/a", "cache/import/a", "cache/profile_photos/a", "cache/photo_clean/a", "cache/backup/a",
            "files/profile_photos/a", "files/saved_files/x/a",
        ).map { File(app.dataDir, it) }
        val picture = checkNotNull(container.imageLoader.diskCache).let { cache ->
            checkNotNull(cache.openEditor("a")).also { cache.fileSystem.write(it.data) { writeUtf8("x") } }.commit()
            cache.directory.toFile()
        }
        files.forEach { it.parentFile!!.mkdirs(); it.writeText("x") }

        assertEquals(ShredResult.Done, container.services.shred.shred(setOf(LINKS, PROFILES)))

        assertEquals(emptyList<File>(), files.filter { it.exists() })
        assertEquals(0, picture.walk().count { it.isFile && !it.name.startsWith("journal") })
    }

    @Test fun anInterruptedEraseEndsBeforeAnythingElseAndTheSharedLinkStays() = runBlocking(Dispatchers.Default) {
        val before = Job()
        StashistaDatabase(app).use { db ->
            SqliteLinkRepository(db, CoroutineScope(before), AppFileKeeper(app)).addNew(listOf(LinkItem(url = OLD, canonicalKey = OLD, title = "Old", domain = "old.example", category = LinkCategory.WEBSITE, folderPath = "Websites", createdAt = 1, updatedAt = 1)))
            SqlitePendingRepository(db).add(SHARED, "waited before the erase", null)
            before.cancelAndJoin()
        }
        marker.parentFile!!.mkdirs()
        marker.writeText(LINKS.name)

        val container = container().also { it.start() }
        val services = container.services
        withTimeout(20_000) {
            val markerAtShare = async { services.pipeline.submit(SaveRequest(SHARED, SaveSource.SHARE)) to marker.exists() }
            services.settings.settings.first { it != null }
            assertFalse("the database answered before the erase was over", marker.exists())
            // Queued, not AlreadyWaiting: the row that waited before is gone, and this one came after the erase.
            assertEquals(SaveResult.Queued to false, markerAtShare.await())
            assertEquals(emptyList<LinkItem>(), services.links.observeAll().first().filter { it.url == OLD })
            assertEquals(SHARED, services.pending.observeAll().first().single().url)
            services.folders.observeAll().first { it.isNotEmpty() }
        }
        assertEquals(emptySet<ShredPart>(), container.leftToErase.value)
    }

    @Test fun whenPartOfTheEraseFailsTheLinkThatArrivedOutlivesTryAgain() = runBlocking(Dispatchers.Default) {
        marker.parentFile!!.mkdirs()
        marker.writeText(API_KEYS.name)
        var broken = true
        val real = FakeSecretStore()
        val secrets = object : SecretStore by real {
            override suspend fun destroy(purpose: SecretPurpose) = if (broken) error("the Keystore does not answer") else real.destroy(purpose)
        }
        val container = AppContainer(app, secretStore = secrets, closeApp = { error("not closed here") }).also { it.start() }
        val services = container.services
        withTimeout(20_000) {
            assertEquals(SaveResult.Queued, services.pipeline.submit(SaveRequest(SHARED, SaveSource.SHARE)))
            assertEquals(setOf(API_KEYS), container.leftToErase.value)
            broken = false
            assertEquals(ShredResult.Done, services.shred.shred(setOf(API_KEYS, LINKS))) // "Try again"
            assertEquals(0, services.pending.observeCount().first())
            container.eraseSettled()
            assertEquals(SHARED, services.pending.observeAll().first { it.isNotEmpty() }.single().url)
        }
        assertEquals(emptySet<ShredPart>(), container.leftToErase.value)
    }

    private companion object {
        const val OLD = "https://old.example/1"
        const val SHARED = "https://shared.example/1"
    }
}
