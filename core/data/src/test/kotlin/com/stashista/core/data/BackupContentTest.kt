package com.stashista.core.data

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.DataCounts
import com.stashista.core.model.ItemAddress
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.LinkTag
import com.stashista.core.model.Outcome
import com.stashista.core.model.SecretPurpose
import com.stashista.core.model.TagSource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The backup of [env], with its own photo folder. */
fun Env.content() = SqliteBackupContent(db, secrets, files, { photosDir }, deleted, now)

suspend fun Env.backup(): ByteArray = ByteArrayOutputStream().also { content().write(it) }.toByteArray()

fun ByteArray.stream() = ByteArrayInputStream(this)

/** Every covered column of every row, ordered, without what a restore makes again (IDs of no meaning, sealed bytes). */
fun Env.dump(db: SQLiteDatabase = this.db.readableDatabase): String = buildString {
    val renumbered = setOf("folders", "creator_sites", "pending", "history", "api_keys", "personal_details", "saved_links")
    for ((table, columns) in SqliteBackupContent.COVERED) {
        val wanted = columns.filter { it != "secret" && it != "secret_id" && !(it == "id" && table in renumbered) }
        val rows = ArrayList<String>()
        db.rawQuery("SELECT ${wanted.joinToString()} FROM $table", null).use { c ->
            while (c.moveToNext()) {
                rows += wanted.indices.joinToString(" | ") { i -> "${wanted[i]}=${value(c, i, wanted[i], table)}" }
            }
        }
        appendLine(table)
        rows.sorted().forEach { appendLine("  $it") }
    }
}

private fun Env.value(c: Cursor, i: Int, column: String, table: String): String? {
    if (c.isNull(i)) return null
    val text = c.getString(i)
    val photo = column == "photo_file" || table == "settings" && column == "value" && c.getString(0) == "photo_file"
    return if (photo) "picture " + File(photosDir, text).readBytes().joinToString() else text
}

private const val JPEG_NAME = "picture.jpg"
private val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)

/** One row or more in every covered table, with no column left at its default. */
suspend fun Env.fill() {
    File(photosDir, JPEG_NAME).writeBytes(JPEG)
    val url = "https://example.com/a"
    val phone = ItemAddress.of(LinkKind.PHONE, "+91 98765 43210")!!
    val full = LinkItem(
        id = 1, url = url, canonicalKey = CanonicalKeys.keyOf(url), title = "A lamp", description = "Warm light",
        imageUrl = "https://example.com/i.jpg", faviconUrl = "https://example.com/f.ico", domain = "example.com",
        category = LinkCategory.PRODUCT, folderPath = "Home/Lamps", socialApp = "Instagram", creatorId = "instagram:ann",
        isImage = true, price = "₹1,299", originalPrice = "₹1,599", priceApprox = true, soldOut = true, inCart = true,
        isOrder = true, orderedAt = 50, categoryLocked = true, titleLocked = true, userSorted = true, aiSortedAt = 60,
        createdAt = 100, updatedAt = 200, detail = "Shop", favourite = true, seenAt = 70, durationSec = 80, brand = "Acme",
        creatorName = "Ann", tags = listOf(LinkTag("Gifts", TagSource.USER, 90)),
    )
    val number = LinkItem(
        id = 2, url = phone.url, canonicalKey = phone.key, title = "Plumber", domain = "", category = LinkCategory.WEBSITE,
        folderPath = "Phone Numbers", createdAt = 101, updatedAt = 101, kind = LinkKind.PHONE, detail = "+91 98765 43210",
    )
    val gone = full.copy(id = 3, url = "$url/gone", canonicalKey = CanonicalKeys.keyOf("$url/gone"))
    db.write { d ->
        FolderSql.seedDefaults(d, 5)
        listOf("Home/Lamps", "Gifts", "Phone Numbers").forEach { FolderSql.ensureTree(d, it, 7) }
        for (link in listOf(full, number)) {
            d.insertOrThrow("links", null, LinkSql.values(link, link.folderPath).apply { put("id", link.id) })
            link.tags.forEach { FolderSql.insertTag(d, link.id, it.folderPath, it.source, it.createdAt) }
        }
        d.execSQL("UPDATE sqlite_sequence SET seq = 3 WHERE name = 'links'")
        fun sql(text: String, vararg args: Any) = d.execSQL(text, args)
        sql("INSERT INTO removed_links(id, canonical_key, link, profiles, removed_at) VALUES(3, ?, ?, '[[1,44]]', 45)", gone.canonicalKey, RemovedSql.encode(gone))
        sql("INSERT INTO pending(url, title, folder_path, added_at, attempts, last_error, extras) VALUES(?,?,?,?,?,?,?)",
            "https://example.com/wait", "Later", "Home", 11, 2, "OFFLINE", PendingSql.encode(com.stashista.core.model.SaveExtras(tags = listOf("x"), brand = "Acme")))
        for (creator in listOf("instagram:ann", "youtube:ann")) {
            sql("INSERT INTO creators VALUES(?, 'Instagram', 'ann', 'Ann', 'https://example.com/ann', 'https://example.com/av.jpg', 12, ?, 1, 13)", creator, org.json.JSONArray(listOf("https://example.com/shop")).toString())
        }
        sql("INSERT INTO creator_matches VALUES('instagram:ann', 'youtube:ann', 'STRONG', 'YES', 14)")
        sql("INSERT INTO creator_sites(creator_id, url, domain, kind, added_by_user, checked_at) VALUES('instagram:ann', 'https://example.com/shop', 'example.com', 'SHOP', 1, 15)")
        sql("INSERT INTO site_prices VALUES('example.com', 10.5, 99.0, 'INR', 'AI', 1, 16)")
        sql("INSERT INTO my_profiles VALUES(1, 'abc123', 'Kitchen', 'My picks', ?, 17)", JPEG_NAME)
        sql("INSERT INTO my_profile_links VALUES(1, 1, 18)")
        sql("INSERT INTO saved_profiles VALUES(1, 'library', 'def456', 'Ravi', 'Tools', 'Good ones', 'Ravi library', '2026-12-01', 19, ?)", JPEG_NAME)
        sql("INSERT INTO saved_folders VALUES(1, 'Tools')")
        sql("INSERT INTO saved_links(profile_id, url, title, description, category, folders, site_name, price_now, price_was, price_currency, sold_out, price_approx, creator_site, creator_handle, image_url) " +
            "VALUES(1, 'https://example.com/drill', 'Drill', 'Strong', 'PRODUCT', '[\"Tools\"]', 'Example', '1', '2', 'INR', 1, 1, 'Instagram', 'ravi', 'https://example.com/d.jpg')")
        sql("INSERT INTO history(url, title, visited_at) VALUES('https://example.com/seen', 'Seen', 20)")
        sql("INSERT INTO settings VALUES('username', 'Sam')")
        sql("INSERT INTO settings VALUES('photo_file', ?)", JPEG_NAME)
        sql("INSERT INTO settings VALUES('video_apps', ?)", "YouTube\nInstagram")
    }
    check(aiKeys.add("groq", "Mine", "test-key-not-real-0001") is Outcome.Ok)
    check(aiKeys.add("groq", "Off", "test-key-not-real-0002") is Outcome.Ok)
    db.write {
        it.execSQL("UPDATE api_keys SET state = 'NOT_WORKING', sort_order = 4")
        it.execSQL("UPDATE api_keys SET enabled = 0 WHERE nickname = 'Off'")
    }
    check(personal.save(com.stashista.core.model.PersonalField(0, "City", "Pune", com.stashista.core.model.FieldType.TEXT)) is Outcome.Ok)
    db.write { it.execSQL("UPDATE personal_details SET sort_order = 3") }
}

@RunWith(RobolectricTestRunner::class)
class BackupContentTest {

    @Test
    fun everyTableAndColumnIsCoveredOrListedAsLeftOut() = envTest { env ->
        val d = env.db.readableDatabase
        val tables = d.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name <> 'android_metadata'", null)
            .use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
        assertEquals("a new table goes into COVERED or LEFT_OUT", tables, SqliteBackupContent.COVERED.keys + SqliteBackupContent.LEFT_OUT)
        for ((table, columns) in SqliteBackupContent.COVERED) {
            val real = d.rawQuery("PRAGMA table_info($table)", null).use { c -> buildSet { while (c.moveToNext()) add(c.getString(1)) } }
            assertEquals("columns of $table", real, columns)
        }
    }

    @Test
    fun everyColumnRoundTrips() = envTest { source ->
        source.fill()
        // Otherwise the comparison below would say nothing about a column that is empty on both sides.
        for ((table, columns) in SqliteBackupContent.COVERED) {
            for (column in columns) {
                val filled = source.db.read { d ->
                    d.rawQuery("SELECT 1 FROM $table WHERE $column IS NOT NULL AND $column NOT IN ('', 0)", null).use { it.moveToFirst() }
                }
                assertTrue("fill $table.$column", filled)
            }
        }
        val bytes = source.backup()
        val target = Env(backgroundScope)
        val counts = target.content().replace(bytes.stream())
        assertEquals(source.dump(), target.dump())
        assertEquals(2, counts.links)
        assertEquals(DataCounts(2, counts.folders, 1, 1, 1, 2, 1, 1), counts)
        val key = target.aiKeys.observeAll().first().first { it.nickname == "Mine" }
        assertEquals("0001", key.last4)
        assertEquals(Outcome.Ok("test-key-not-real-0001"), target.aiKeys.secret(key.id))
        assertEquals("Pune", target.personal.observe().first().fields.single().value)
        // The same content again, from a merge, is nothing new.
        assertEquals(DataCounts(), target.content().read(bytes.stream()))
        assertEquals(source.dump(), target.dump())
    }
}
