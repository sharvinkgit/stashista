package com.stashista.core.data

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.fake.FakeFileKeeper
import com.stashista.core.model.fake.FakeSecretStore
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** A database with the three repositories and a clock that moves forward by one on every reading. */
class Env(private val scope: kotlinx.coroutines.CoroutineScope) {
    val db = newDb()
    private val clock = AtomicLong(10_000)
    val now: () -> Long = { clock.incrementAndGet() }
    val deleted = DeletedKeys()
    val files = FakeFileKeeper()
    val links = SqliteLinkRepository(db, scope, files, deleted, now)
    val folders = SqliteFolderRepository(db, deleted, now)
    val pending = SqlitePendingRepository(db, now)
    val creators = SqliteCreatorRepository(db, now)
    val sitePrices = SqliteSitePriceRepository(db)
    val history = SqliteHistoryRepository(db, now)
    val photosDir: java.io.File = java.nio.file.Files.createTempDirectory("stashista-photos").toFile()
    val profiles = SqliteProfileRepository(db, { photosDir }, now)
    val secrets = FakeSecretStore()
    val personal = SqlitePersonalDetailsRepository(db, secrets)
    val aiKeys = SqliteAiKeyRepository(db, secrets, now)
    val aiStore = SqliteAiStore(db, now)
    val settings by lazy { SqliteSettingsRepository(db, scope) } // reads at once, so only tests that need it start it

    suspend fun count(table: String): Long = db.read { it.count(table) }
    suspend fun folderPaths(): List<String> = folders.paths()
    suspend fun folderOrigin(path: String): String? = db.read { d ->
        d.rawQuery("SELECT origin FROM folders WHERE path = ?", arrayOf(path)).use { if (it.moveToFirst()) it.getString(0) else null }
    }
}

fun envTest(block: suspend TestScope.(Env) -> Unit) = runTest {
    val env = Env(backgroundScope)
    try {
        block(env)
    } finally {
        // Stop the repositories' observers first: closing the database under a running read fails the test.
        backgroundScope.coroutineContext.job.children.toList().forEach { it.cancelAndJoin() }
        env.db.close()
    }
}

/** A website link with its own key. */
fun link(
    url: String,
    title: String = "Title of $url",
    folder: String = "Websites/example.com",
    category: LinkCategory = LinkCategory.WEBSITE,
    created: Long = 1_000,
) = LinkItem(
    url = url,
    canonicalKey = "key:$url",
    title = title,
    domain = "example.com",
    category = category,
    folderPath = folder,
    createdAt = created,
    updatedAt = created,
)
