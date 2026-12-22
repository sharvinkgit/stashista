package com.stashista.core.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** The file on disk was made by a newer Stashista. It is left untouched. */
class DatabaseTooNewException(val found: Int, val known: Int) :
    SQLiteException("This data was saved by a newer version of Stashista (database version $found; this app knows $known). Update the app. Nothing was changed.")

/** A shred closed the write gate. A cancellation, so work that started before it ends quietly. */
class WritesRefusedException : CancellationException("Data is being erased")

/**
 * SQLite storage (PLAN section 5). Repositories use only [write], [read] and [observe]:
 *
 * - [write] runs one immediate transaction on a single writer thread, so there is one writer at a time and
 *   no thread hop inside a transaction. Tables are announced to [observe] only after the commit.
 * - [read] runs on the IO pool; with write-ahead logging reads run in parallel with the writer.
 *
 * With [held] true all three wait for [release]: an erase that was cut off is finished first. The shred itself does not wait.
 */
class StashistaDatabase(context: Context, name: String = FILE_NAME, held: Boolean = false) :
    SQLiteOpenHelper(context.applicationContext, name, null, VERSION) {

    init {
        setWriteAheadLoggingEnabled(true)
    }

    private val versions = MutableStateFlow<Map<String, Long>>(emptyMap())

    /** Table name to change counter, as in v1.2. */
    val changes: StateFlow<Map<String, Long>> = versions.asStateFlow()

    // One thread, started on demand and ended when idle. It is the only place a write transaction runs.
    private val writer: CoroutineDispatcher = ThreadPoolExecutor(
        1, 1, 30, TimeUnit.SECONDS, LinkedBlockingQueue(),
    ) { task -> Thread(task, "stashista-db-writer").apply { isDaemon = true } }
        .apply { allowCoreThreadTimeOut(true) }
        .asCoroutineDispatcher()

    private enum class Gate { OPEN, WAIT, REFUSE }

    private val gate = MutableStateFlow(Gate.OPEN)
    private val holder = Mutex()
    private val released = CompletableDeferred<Unit>().apply { if (!held) complete(Unit) }

    fun release() {
        released.complete(Unit)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
        // Deleted data is overwritten (SECURITY_PLAN 6.4). Reads the answer, so the statement is also valid where it returns a row.
        db.rawQuery("PRAGMA secure_delete=ON", null).use { it.moveToFirst() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        Schema.V1.forEach(db::execSQL)
        Schema.V2.forEach(db::execSQL)
    }

    /** SQLiteOpenHelper runs this and the new version number in one transaction: a step that fails leaves the old file as it was. */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) Schema.V2.forEach(db::execSQL)
    }

    /** Never deletes. Opening stops with a clear error and the file stays as it is. */
    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw DatabaseTooNewException(found = oldVersion, known = newVersion)
    }

    /**
     * Runs [block] in an immediate transaction on the writer thread. If [block] throws, everything is rolled back and nothing
     * is announced. After the commit, [tables] are announced. [block] is not `suspend`: no network, no waiting inside.
     * While a restore or a backup holds the write gate this waits; while a shred has closed it, it throws
     * [WritesRefusedException].
     */
    suspend fun <T> write(vararg tables: String, block: (SQLiteDatabase) -> T): T {
        released.await()
        if (gate.value == Gate.WAIT) gate.first { it != Gate.WAIT }
        return transaction(tables, gated = true, block)
    }

    /** [write] for whoever holds or closed the gate (restore, backup, shred). Everybody else uses [write]. */
    internal suspend fun <T> writeThroughGate(vararg tables: String, block: (SQLiteDatabase) -> T): T =
        transaction(tables, gated = false, block)

    private suspend fun <T> transaction(tables: Array<out String>, gated: Boolean, block: (SQLiteDatabase) -> T): T =
        withContext(writer) {
            // Asked on the writer thread: a write that was already waiting in its queue is refused too.
            if (gated && gate.value == Gate.REFUSE) throw WritesRefusedException()
            val db = writableDatabase
            db.beginTransactionNonExclusive()
            val result = try {
                val value = block(db)
                db.setTransactionSuccessful()
                value
            } finally {
                db.endTransaction()
            }
            // Inside withContext, so a cancelled caller cannot skip the message of a transaction that did commit.
            notifyChanged(*tables)
            result
        }

    /** Every [write] waits until [block] ends, however it ends. [block] writes with [writeThroughGate]. */
    internal suspend fun <T> holdWrites(block: suspend () -> T): T = holder.withLock {
        if (!gate.compareAndSet(Gate.OPEN, Gate.WAIT)) throw WritesRefusedException()
        try {
            block()
        } finally {
            gate.compareAndSet(Gate.WAIT, Gate.OPEN) // a shred that closed the gate meanwhile stays
        }
    }

    /** For a shred: from now on every [write] throws. Returns when the write that is running has ended. */
    internal suspend fun refuseWrites() {
        gate.value = Gate.REFUSE
        withContext(writer) {}
    }

    internal fun openWrites() {
        gate.value = Gate.OPEN
    }

    /**
     * After a shred: rewrites the file and empties the write-ahead log, so deleted rows are in neither (SECURITY_PLAN 6.4).
     * False = a reader kept the log from being emptied.
     */
    internal suspend fun compact(): Boolean = withContext(writer) {
        val db = writableDatabase
        db.execSQL("VACUUM")
        db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() && it.getInt(0) == 0 }
    }

    /** Runs [block] on the IO pool against the database. Use for queries only. */
    suspend fun <T> read(block: (SQLiteDatabase) -> T): T {
        released.await()
        return withContext(Dispatchers.IO) { block(readableDatabase) }
    }

    /** Announces that [tables] changed. Called by [write]; call it yourself only after a commit made some other way. */
    fun notifyChanged(vararg tables: String) {
        if (tables.isEmpty()) return
        versions.update { current ->
            val next = HashMap(current)
            tables.forEach { next[it] = (next[it] ?: 0L) + 1L }
            next
        }
    }

    /** Emits [query] at once and again after each commit that touched one of [tables]. Equal results are not repeated. */
    fun <T> observe(vararg tables: String, query: (SQLiteDatabase) -> T): Flow<T> {
        val watched = tables.toList()
        return versions
            .onStart { released.await() }
            .map { map -> watched.map { map[it] ?: 0L } }
            .distinctUntilChanged()
            .map { query(readableDatabase) }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)
    }

    companion object {
        const val FILE_NAME = "stashista.db"
        const val VERSION = 2
    }
}
