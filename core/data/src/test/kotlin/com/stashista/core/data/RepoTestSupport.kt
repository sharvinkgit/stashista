package com.stashista.core.data

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import java.util.concurrent.atomic.AtomicLong

/** A database with the three repositories and a clock that moves forward by one on every reading. */
class Env(scope: kotlinx.coroutines.CoroutineScope) {
    val db = newDb()
    private val clock = AtomicLong(10_000)
    val now: () -> Long = { clock.incrementAndGet() }
    val deleted = DeletedKeys()
    val links = SqliteLinkRepository(db, scope, deleted, now)
    val folders = SqliteFolderRepository(db, deleted, now)
    val pending = SqlitePendingRepository(db, now)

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
