package com.stashista.core.model.fake

import com.stashista.core.model.BackupError
import com.stashista.core.model.BackupResult
import com.stashista.core.model.BackupService
import com.stashista.core.model.DataCounts
import com.stashista.core.model.Decoded
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderSources
import com.stashista.core.model.ImportError
import com.stashista.core.model.ImportInbox
import com.stashista.core.model.LinkPayloadCodec
import com.stashista.core.model.Outcome
import com.stashista.core.model.PhotoSanitizer
import com.stashista.core.model.PrivacyWarning
import com.stashista.core.model.SecretPurpose
import com.stashista.core.model.SecretRead
import com.stashista.core.model.SecretStore
import com.stashista.core.model.SharePlan
import com.stashista.core.model.SharePlanner
import com.stashista.core.model.ShareSender
import com.stashista.core.model.ShareTarget
import com.stashista.core.model.SharedLink
import com.stashista.core.model.SharedLinks
import com.stashista.core.model.SharedProfile
import com.stashista.core.model.ShredPart
import com.stashista.core.model.ShredResult
import com.stashista.core.model.ShredService
import com.stashista.core.model.StagedImport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.first

/** Round-trips links through a table instead of a real encoding. Unknown payloads are DAMAGED. */
class FakeLinkPayloadCodec : LinkPayloadCodec {
    private val encoded = mutableListOf<SharedLink>()

    override fun encode(link: SharedLink): String = synchronized(encoded) {
        encoded += link
        "fake-${encoded.lastIndex}"
    }

    override fun decode(payload: String): Decoded<SharedLink> = synchronized(encoded) {
        payload.removePrefix("fake-").toIntOrNull()?.let(encoded::getOrNull)?.let { Decoded.Ok(it) }
            ?: Decoded.Failed(ImportError.DAMAGED)
    }
}

/** A staged import held in memory. */
class FakeStagedImport(
    override val profile: SharedProfile,
    private val links: List<SharedLink> = emptyList(),
    private val folders: List<String> = links.flatMap { it.folders }.distinct(),
    override val skipped: Int = 0,
    override val token: String = "token-${profile.id}",
) : StagedImport {
    var discarded = false
        private set

    override val linkCount get() = links.size
    override val folderCount get() = folders.size
    override suspend fun folders() = folders
    override fun links(): Flow<SharedLink> = links.asFlow()
    override suspend fun discard() {
        discarded = true
    }
}

/** [open] answers [openResult]; an opened import can be found by its token until it is discarded. */
class FakeImportInbox : ImportInbox {
    var openResult: Decoded<StagedImport> = Decoded.Failed(ImportError.NOT_OURS)
    private val open = mutableMapOf<String, StagedImport>()

    override suspend fun open(source: String): Decoded<StagedImport> = openResult.also { result ->
        if (result is Decoded.Ok) synchronized(open) { open[result.value.token] = result.value }
    }

    override fun find(token: String): StagedImport? =
        synchronized(open) { open[token] }?.takeUnless { it is FakeStagedImport && it.discarded }
}

/** Plans from the source's tree, with the [warnings] a test sets. Files are not written. */
class FakeSharePlanner(private val sources: FolderSources = FakeFolderSources()) : SharePlanner {
    var warnings: Map<Long, PrivacyWarning> = emptyMap()
    var result: Outcome<String> = Outcome.Ok("content://fake/share.stashista")

    override suspend fun plan(ref: FolderSourceRef): SharePlan {
        val source = sources.open(ref)
        val (links, others) = source.observeLinks(null).first().partition(SharedLinks::canShare)
        return SharePlan(ref, source.observeTree().first(), warnings, links, others.size)
    }

    override suspend fun createFile(
        plan: SharePlan,
        folders: Set<String>,
        includeLinks: Set<Long>,
        withPhoto: Boolean,
    ) = result
}

/** Records what was sent. [result] answers every call; NOT_FOUND = no app to send with. */
class FakeShareSender(override var hasWhatsApp: Boolean = true) : ShareSender {
    val texts = mutableListOf<Triple<String, String?, ShareTarget>>()
    val files = mutableListOf<Pair<String, ShareTarget>>()
    var result: Outcome<Unit> = Outcome.Ok(Unit)

    override fun sendText(text: String, subject: String?, target: ShareTarget): Outcome<Unit> {
        texts += Triple(text, subject, target)
        return result
    }

    override fun sendFile(contentUri: String, target: ShareTarget): Outcome<Unit> {
        files += contentUri to target
        return result
    }

    val kept = mutableListOf<String>()

    override suspend fun sendKept(id: String): Outcome<Unit> {
        kept += id
        return result
    }
}

/** Every step succeeds with [counts], unless [error] is set. */
class FakeBackupService : BackupService {
    var counts = DataCounts()
    var error: BackupError? = null

    private fun <T> answer(value: T): BackupResult<T> = error?.let { BackupResult.Failed(it) } ?: BackupResult.Ok(value)

    override suspend fun export(target: String, password: CharArray) = answer(counts)
    override suspend fun check(source: String) = answer("backup-token")
    override suspend fun preview(token: String, password: CharArray) = answer(counts)
    override suspend fun import(token: String) = answer(counts)
    override suspend fun discard(token: String) = Unit
}

class FakeShredService : ShredService {
    val shredded = mutableListOf<Set<ShredPart>>()
    var result: ShredResult = ShredResult.Done

    override suspend fun shredEverything(): ShredResult {
        shredded += ShredPart.entries.toSet()
        return ShredResult.AppWillClose
    }

    override suspend fun shred(parts: Set<ShredPart>): ShredResult {
        shredded += parts
        return result
    }

    override suspend fun finishInterrupted(): ShredResult? = null
}

/** Returns a new name for the cleaned photo, unless [result] is set. */
class FakePhotoSanitizer : PhotoSanitizer {
    var result: Outcome<String>? = null
    override suspend fun clean(source: String) = result ?: Outcome.Ok("$source.clean.jpg")
}

/**
 * Seals without encryption, but bound to purpose and place like the real store: a value opened at another place,
 * or after [destroy], is [SecretRead.Lost]. Set [busy] to get [SecretRead.TryAgain] when opening, [sealFailure] to make sealing fail.
 */
class FakeSecretStore : SecretStore {
    var busy = false
    var sealFailure: Failure? = null
    private val generation = mutableMapOf<SecretPurpose, Int>()

    private fun header(purpose: SecretPurpose, place: String) =
        "${purpose.name}|${synchronized(generation) { generation[purpose] ?: 0 }}|$place|"

    override suspend fun seal(purpose: SecretPurpose, place: String, plain: String): Outcome<ByteArray> =
        sealFailure?.let { Outcome.Failed(it) } ?: Outcome.Ok((header(purpose, place) + plain).encodeToByteArray())

    override suspend fun open(purpose: SecretPurpose, place: String, sealed: ByteArray): SecretRead {
        if (busy) return SecretRead.TryAgain
        val text = sealed.decodeToString()
        val header = header(purpose, place)
        return if (text.startsWith(header)) SecretRead.Ok(text.removePrefix(header)) else SecretRead.Lost
    }

    override suspend fun destroy(purpose: SecretPurpose) =
        synchronized(generation) { generation[purpose] = (generation[purpose] ?: 0) + 1 }
}
