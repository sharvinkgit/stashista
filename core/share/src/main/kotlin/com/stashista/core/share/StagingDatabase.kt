package com.stashista.core.share

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteStatement
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SharedCreator
import com.stashista.core.model.SharedLink
import com.stashista.core.model.SharedPrice
import com.stashista.core.model.SharedProfile
import com.stashista.core.model.StagedImport
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/** The links of one received file, on disk because 20,000 full ones can fill the memory of a small phone. */
internal class StagingDatabase(private val file: File) {
    private val db = SQLiteDatabase.openOrCreateDatabase(file, null).apply {
        execSQL( // at once: a file may have no list of links
            "CREATE TABLE links(id INTEGER PRIMARY KEY, url TEXT, title TEXT, description TEXT, category TEXT, places TEXT, site_name TEXT, " +
                "price_now TEXT, price_was TEXT, price_currency TEXT, sold_out INTEGER, price_approx INTEGER, " +
                "creator_site TEXT, creator_handle TEXT, image_url TEXT)",
        )
    }

    /** Runs [block] with a function that adds a link. [SharedLink.folders] is not stored, only `places`. */
    fun fill(block: (add: (link: SharedLink, places: List<Int>) -> Unit) -> Unit) {
        db.beginTransaction()
        try {
            db.compileStatement("INSERT INTO links VALUES(NULL,?,?,?,?,?,?,?,?,?,?,?,?,?,?)").use { row ->
                block { link, places ->
                    row.clearBindings()
                    row.bindString(1, link.url)
                    row.bindString(2, link.title)
                    row.bindString(3, link.description)
                    row.bindString(4, link.category.name)
                    row.bindString(5, places.joinToString(","))
                    row.bindText(6, link.siteName)
                    row.bindText(7, link.price?.now)
                    row.bindText(8, link.price?.was)
                    row.bindText(9, link.price?.currency)
                    row.bindLong(10, if (link.price?.sold == true) 1 else 0)
                    row.bindLong(11, if (link.price?.approx == true) 1 else 0)
                    row.bindText(12, link.creator?.site)
                    row.bindText(13, link.creator?.handle)
                    row.bindText(14, link.imageUrl)
                    row.executeInsert()
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun SQLiteStatement.bindText(at: Int, text: String?) = if (text == null) bindNull(at) else bindString(at, text)

    /** In the order of the file. [folders] are the paths that the stored places point to. */
    fun links(folders: List<String>): Flow<SharedLink> = flow {
        db.rawQuery("SELECT * FROM links ORDER BY id", null).use { c ->
            while (c.moveToNext()) {
                emit(
                    SharedLink(
                        url = c.getString(1),
                        title = c.getString(2),
                        description = c.getString(3),
                        category = LinkCategory.fromName(c.getString(4)),
                        folders = c.getString(5).split(',').filter { it.isNotEmpty() }.map { folders[it.toInt()] },
                        siteName = c.getString(6),
                        price = c.getString(7)?.let { SharedPrice(it, c.getString(8), c.getString(9), c.getInt(10) != 0, c.getInt(11) != 0) },
                        creator = c.getString(12)?.let { SharedCreator(it, c.getString(13)) },
                        imageUrl = c.getString(14),
                    ),
                )
            }
        }
    }

    fun delete() {
        db.close()
        SQLiteDatabase.deleteDatabase(file) // its journal too
    }
}

/** A checked file that waits for the person's answer. The folders are few (5,000 at most), so they stay in memory. */
internal class SqliteStagedImport(
    override val token: String,
    override val profile: SharedProfile,
    override val linkCount: Int,
    override val skipped: Int,
    private val folders: List<String>,
    private val database: StagingDatabase,
) : StagedImport {
    private val gone = MutableStateFlow(false)
    val discarded: StateFlow<Boolean> = gone

    override val folderCount get() = folders.size
    override suspend fun folders() = folders

    /** IOException when the import is or gets discarded, so that half of it is never saved. */
    override fun links(): Flow<SharedLink> = database.links(folders)
        .catch { e -> throw if (e is IllegalStateException && e !is CancellationException) IOException("discarded") else e }
        .flowOn(Dispatchers.IO)

    override suspend fun discard() = withContext(Dispatchers.IO) { if (gone.compareAndSet(expect = false, update = true)) database.delete() }
}
