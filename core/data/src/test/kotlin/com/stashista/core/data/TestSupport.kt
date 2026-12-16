package com.stashista.core.data

import android.database.sqlite.SQLiteDatabase
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.nio.file.Files

fun newDb(file: File = tempFile()): StashistaDatabase = StashistaDatabase(RuntimeEnvironment.getApplication(), file.absolutePath)

fun tempFile(name: String = "stashista.db"): File = Files.createTempDirectory("stashista-db").toFile().resolve(name).also { it.parentFile?.deleteOnExit() }

/** The stored database files, `v1.db`, `v2.db` and so on. */
fun storedFiles(): List<File> {
    val dir = File(System.getProperty("user.dir"), "src/test/resources/db")
    return dir.listFiles { f -> Regex("""v\d+\.db""").matches(f.name) }.orEmpty().sortedBy { it.name.filter(Char::isDigit).toInt() }
}

/**
 * Tables, columns, indexes and foreign keys as plain text. Used for the committed dump and to compare a fresh install with an
 * upgraded file, so it describes structure and ignores the order in which columns were added.
 */
fun schemaDump(db: SQLiteDatabase): String = buildString {
    val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name", null)
        .use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
    for (table in tables) {
        appendLine("table $table")
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            val rows = generateSequence { if (c.moveToNext()) c else null }.map {
                "  column ${it.getString(1)} ${it.getString(2)} notnull=${it.getInt(3)} default=${it.getString(4)} pk=${it.getInt(5)}"
            }.toList()
            rows.sorted().forEach(::appendLine)
        }
        db.rawQuery("PRAGMA foreign_key_list($table)", null).use { c ->
            val rows = generateSequence { if (c.moveToNext()) c else null }.map {
                "  fk ${it.getString(3)} -> ${it.getString(2)}(${it.getString(4)}) delete=${it.getString(6)}"
            }.toList()
            rows.sorted().forEach(::appendLine)
        }
        db.rawQuery("SELECT name, sql FROM sqlite_master WHERE type='index' AND tbl_name=? AND sql IS NOT NULL ORDER BY name", arrayOf(table)).use { c ->
            while (c.moveToNext()) appendLine("  index ${c.getString(0)}: ${c.getString(1).replace(Regex("\\s+"), " ")}")
        }
    }
}

fun SQLiteDatabase.count(table: String): Long = rawQuery("SELECT COUNT(*) FROM $table", null).use { it.moveToFirst(); it.getLong(0) }

fun SQLiteDatabase.userVersion(): Int = rawQuery("PRAGMA user_version", null).use { it.moveToFirst(); it.getInt(0) }

fun SQLiteDatabase.pragma(name: String): String = rawQuery("PRAGMA $name", null).use { it.moveToFirst(); it.getString(0) }

/** The exception of type [E] that [block] throws; fails if nothing or another type is thrown. */
inline fun <reified E : Throwable> assertFailsWith(block: () -> Unit): E {
    try {
        block()
    } catch (e: Throwable) {
        if (e is E) return e
        throw AssertionError("Expected ${E::class.simpleName} but got $e", e)
    }
    throw AssertionError("Expected ${E::class.simpleName} but nothing was thrown")
}
