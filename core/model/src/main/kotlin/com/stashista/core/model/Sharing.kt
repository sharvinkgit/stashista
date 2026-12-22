package com.stashista.core.model

import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.flow.Flow

data class SharedPrice(
    val now: String?,
    val was: String?,
    val currency: String?,
    val sold: Boolean,
    val approx: Boolean,
)

data class SharedCreator(val site: String, val handle: String)

data class SharedLink(
    val url: String,
    val title: String,
    val description: String,
    val category: LinkCategory,
    val folders: List<String>,
    val siteName: String?,
    val price: SharedPrice?,
    val creator: SharedCreator?,
    val imageUrl: String?,
)

data class SharedProfile(
    val library: Boolean,
    val id: String,
    val owner: String,
    val name: String?,
    val about: String?,
    val date: String,
    val photoJpeg: ByteArray?,
)

enum class ImportError { NOT_OURS, IS_A_BACKUP, NEWER_VERSION, TOO_LARGE, DAMAGED, NOTHING_USABLE, BAD_ADDRESS }

sealed interface Decoded<out T> {
    data class Ok<out T>(val value: T) : Decoded<T>
    data class Failed(val error: ImportError) : Decoded<Nothing>
}

interface LinkPayloadCodec {
    fun encode(link: SharedLink): String? // null = too long, share the plain link
    fun decode(payload: String): Decoded<SharedLink>
}

interface StashistaFileWriter {
    suspend fun write(profile: SharedProfile, folders: List<String>, links: Flow<SharedLink>, out: OutputStream)
}

interface StashistaFileReader { suspend fun read(input: InputStream): Decoded<StagedImport> }

/**
 * Holds open previews by token, so a screen only needs the token.
 * Null from [find] = gone (app restarted): ask to open the file again.
 */
interface ImportInbox {
    suspend fun open(source: String): Decoded<StagedImport> // content:// address
    fun find(token: String): StagedImport?
}

interface StagedImport { // rows are in a temporary database, not in memory
    val token: String
    val profile: SharedProfile
    val linkCount: Int
    val folderCount: Int
    val skipped: Int
    suspend fun folders(): List<String> // also the empty ones
    /** Must not touch the database: saveSnapshot collects it on the single database writer thread (runBlocking). */
    fun links(): Flow<SharedLink>
    suspend fun discard()
}

enum class PrivacyWarning { SECRET_IN_URL, LOCAL_ADDRESS }

enum class ShareTarget { WHATSAPP, ANY_APP }

/** Implemented in :app. Starts the system share; never takes an Intent from outside. */
interface ShareSender {
    val hasWhatsApp: Boolean // com.whatsapp or com.whatsapp.w4b installed (listed in <queries>)
    fun sendText(text: String, subject: String?, target: ShareTarget): Outcome<Unit> // NOT_FOUND = no app
    /** [contentUri] must be one SharePlanner.createFile returned. Read-only grant, type application/octet-stream. */
    fun sendFile(contentUri: String, target: ShareTarget): Outcome<Unit>
    /** A kept file, through the list of apps. [id] is the part after "kept:". NOT_FOUND = the file is gone, or no app. */
    suspend fun sendKept(id: String): Outcome<Unit>
}

interface SharePlanner { // what would be sent, before anything is written
    suspend fun plan(ref: FolderSourceRef): SharePlan
    /** Returns a content:// address. */
    suspend fun createFile(
        plan: SharePlan,
        folders: Set<String>,
        includeLinks: Set<Long>,
        withPhoto: Boolean,
    ): Outcome<String>
}

data class SharePlan(
    val ref: FolderSourceRef,
    val tree: FolderTree,
    val warnings: Map<Long, PrivacyWarning>, // warned links start unticked
    val links: List<LinkItem> = emptyList(), // all that can be sent; createFile sends from this list, so what was shown is what goes
    val leftOut: Int = 0, // phone numbers, emails, typed places and kept files: never sent
) {
    /**
     * The links [SharePlanner.createFile] would send. A link goes when one of its own folders is ticked: a ticked parent does not
     * count, so [folders] must name every ticked folder. "" stands for links without a folder.
     */
    fun chosen(folders: Set<String>, includeLinks: Set<Long>): List<LinkItem> {
        val ticked = folders.mapTo(HashSet()) { it.lowercase() }
        return links.filter { link ->
            link.id in includeLinks && link.allFolderPaths.ifEmpty { listOf("") }.any { it.lowercase() in ticked }
        }
    }
}
