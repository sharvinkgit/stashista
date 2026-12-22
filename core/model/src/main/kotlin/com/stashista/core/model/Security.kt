package com.stashista.core.model

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.CharBuffer

enum class SecretPurpose { API_KEYS, PERSONAL_DETAILS } // one Keystore key each, so Shred can destroy one

sealed interface SecretRead {
    data class Ok(val plain: String) : SecretRead
    data object TryAgain : SecretRead // temporary error: nothing is deleted
    data object Lost : SecretRead // key gone or value changed: the row is kept and marked
}

interface SecretStore {
    /**
     * [place] is "table/secretId/column". It is bound to the value, so rows cannot be swapped.
     * Call before opening a transaction.
     */
    suspend fun seal(purpose: SecretPurpose, place: String, plain: String): Outcome<ByteArray>
    suspend fun open(purpose: SecretPurpose, place: String, sealed: ByteArray): SecretRead
    suspend fun destroy(purpose: SecretPurpose)
}

data class DataCounts(
    val links: Int = 0,
    val folders: Int = 0,
    val profiles: Int = 0,
    val savedProfiles: Int = 0,
    val personalDetails: Int = 0,
    val apiKeys: Int = 0,
    val history: Int = 0,
    val waiting: Int = 0,
)

enum class BackupError {
    NOT_A_BACKUP, NEWER_VERSION, DAMAGED, OTHER_PHONE, WRONG_PASSWORD, WEAK_PASSWORD, NO_DEVICE_ID, TOO_LARGE, STORAGE,
}

sealed interface BackupResult<out T> {
    data class Ok<out T>(val value: T) : BackupResult<T>
    data class Failed(val error: BackupError) : BackupResult<Nothing>
}

/** The rule for a backup password, here so that the screen can use it before [BackupService.export] does. */
object BackupPassword {
    const val MIN_LENGTH = 10 // code points
    private val COMMON = listOf(
        "1234567890", "0123456789", "0987654321", "9876543210", "12345678910", "123456789a", "1234567890a", "a123456789",
        "qwertyuiop", "qwerty1234", "qwerty12345", "qwerty123456", "1q2w3e4r5t", "1qaz2wsx3edc", "abcdefghij", "abcd123456",
        "password12", "password123", "password1234", "password12345", "passw0rd123", "iloveyou12", "iloveyou123", "welcome123",
        "welcome1234", "admin12345", "india12345", "linknest123",
    )

    /** Too short, nearly one letter repeated, or one of the most used passwords. */
    fun isWeak(password: CharArray): Boolean =
        Character.codePointCount(password, 0, password.size) < MIN_LENGTH || password.distinct().size < 4 ||
            COMMON.any { it.contentEquals(CharBuffer.wrap(password), ignoreCase = true) }
}

/**
 * Addresses are content:// strings from the system file picker. A password array is overwritten before the call returns.
 * STORAGE = the file or the phone's storage cannot be read or written, or the token is no longer known: choose the file again.
 */
interface BackupService {
    /**
     * Ok only after the finished file was read back and checked; [AppSettings.lastBackupAt] is stored then.
     * After a failure the unfinished file is deleted, so the person picks a place again.
     */
    suspend fun export(target: String, password: CharArray): BackupResult<DataCounts>
    suspend fun check(source: String): BackupResult<String> // before the password; returns a token
    suspend fun preview(token: String, password: CharArray): BackupResult<DataCounts> // what would be added
    suspend fun import(token: String): BackupResult<DataCounts> // after a preview; merges, nothing is deleted
    suspend fun discard(token: String) // the person left before importing: forgets the key and the copy of the file
}

/** Thrown by [BackupContent]; nothing was changed. */
class BackupContentException(val error: BackupError) : IOException(error.name)

/**
 * Implemented in :core:data, used by BackupService. Plain JSON, streamed. [read] and [replace] are one transaction each and
 * read [input] to its end before they commit, so an [IOException] from it (a damaged last piece) changes nothing.
 * The streams are not closed.
 */
interface BackupContent {
    suspend fun write(out: OutputStream): DataCounts
    suspend fun count(input: InputStream): DataCounts // what [read] would add; nothing is changed
    suspend fun read(input: InputStream): DataCounts // merge: nothing is deleted
    suspend fun replace(input: InputStream): DataCounts // what was here goes, the backup's content comes
}

enum class ShredPart { LINKS, PROFILES, API_KEYS, PERSONAL_DETAILS, HISTORY, IMAGE_CACHE }

sealed interface ShredResult {
    data object Done : ShredResult
    data object AppWillClose : ShredResult // the app ends in a moment; if anything is left, the next start erases it
    data class Incomplete(val parts: Set<ShredPart>) : ShredResult
}

interface ShredService {
    suspend fun shredEverything(): ShredResult
    suspend fun shred(parts: Set<ShredPart>): ShredResult

    /** At start, before a WebView or anything else uses the data. Null = no shred was interrupted. */
    suspend fun finishInterrupted(): ShredResult?
}

/** In :core:model, so data, domain, share and :app can each register what they own. Must be safe to run twice. */
interface ShredTarget {
    val parts: Set<ShredPart>
    suspend fun stop()
    suspend fun erase(parts: Set<ShredPart>)
    suspend fun resume() // after a partial shred: open the write gate, restart work
}

interface PhotoSanitizer { suspend fun clean(source: String): Outcome<String> } // new 512 px file name, no metadata
