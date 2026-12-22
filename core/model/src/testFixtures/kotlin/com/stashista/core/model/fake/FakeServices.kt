package com.stashista.core.model.fake

import com.stashista.core.model.CopyResult
import com.stashista.core.model.CreatorService
import com.stashista.core.model.Failure
import com.stashista.core.model.FileKeeper
import com.stashista.core.model.FolderSource
import com.stashista.core.model.ItemDraft
import com.stashista.core.model.KeptFile
import com.stashista.core.model.KeptFileRef
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.LinkOpener
import com.stashista.core.model.LinkOrganizer
import com.stashista.core.model.LinkPeek
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.LinkTools
import com.stashista.core.model.OpenWith
import com.stashista.core.model.OrganizeState
import com.stashista.core.model.Outcome
import com.stashista.core.model.PendingRepository
import com.stashista.core.model.PriceService
import com.stashista.core.model.ProcessingState
import com.stashista.core.model.RefreshState
import com.stashista.core.model.SaveExtras
import com.stashista.core.model.SavePipeline
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.allFolderPaths
import com.stashista.core.model.withExtras
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

// Scripted fakes: they record what was asked, and answer with values a test can change.

/** Records requests and answers [result]. A `Queued` result really adds the row to [pending], as the contract says. */
class FakeSavePipeline(
    private val pending: PendingRepository = FakePendingRepository(),
    private val links: LinkRepository = FakeLinkRepository(),
    private val now: () -> Long = System::currentTimeMillis,
) : SavePipeline {
    override val state = MutableStateFlow(ProcessingState())
    var result: SaveResult = SaveResult.Queued
    val submitted = mutableListOf<SaveRequest>()
    val reprocessed = mutableListOf<Long>()
    var processNowCalls = 0

    override suspend fun submit(request: SaveRequest): SaveResult {
        submitted += request
        if (result == SaveResult.Queued) {
            pending.add(request.url, request.title, request.folderPath)
            if (request.extras != SaveExtras()) pending.addExtras(request.url, request.extras)
        }
        return result
    }

    override fun processNow(): Boolean {
        processNowCalls++
        return !state.value.running
    }

    override suspend fun reprocess(id: Long): Outcome<Unit> {
        reprocessed += id
        return if (links.get(id) != null) Outcome.Ok(Unit) else Outcome.Failed(Failure.NOT_FOUND)
    }

    /** Copies the chosen rows of [source] with [LinkRepository.addNew]; rows get new library IDs. */
    override suspend fun copyIntoLibrary(source: FolderSource, linkIds: Set<Long>, folderPath: String?): CopyResult {
        val time = now()
        val rows = source.observeLinks(null).first().filter { it.id in linkIds }
        return links.addNew(
            rows.map { it.copy(id = 0, folderPath = folderPath ?: it.folderPath, createdAt = time, updatedAt = time) },
        )
    }

    val cancelled = mutableListOf<Pair<String, Long>>()

    /** Matches [url] exactly (no normalising): the waiting row first, else a library link created at or after [since]. */
    override suspend fun cancel(url: String, since: Long): Boolean {
        cancelled += url to since
        pending.observeAll().first().find { it.url == url }?.let {
            pending.remove(it.id)
            return true
        }
        val link = links.findByUrl(url)?.takeIf { it.createdAt >= since } ?: return false
        links.delete(listOf(link.id))
        return true
    }

    var peekResult: Outcome<LinkPeek> = Outcome.Ok(LinkPeek())
    val peeked = mutableListOf<String>()

    override suspend fun peek(url: String): Outcome<LinkPeek> {
        peeked += url
        return peekResult
    }

    /** Matches [url] exactly, like [cancel]. */
    override suspend fun addExtras(url: String, since: Long, extras: SaveExtras): Boolean {
        if (pending.addExtras(url, extras)) return true
        val link = links.findByUrl(url)?.takeIf { it.createdAt >= since } ?: return false
        val folders = links.observeAll().first().flatMap { it.allFolderPaths }
        return links.mutate(link.id) { it.withExtras(extras, folders, now()) } != null
    }

    val savedItems = mutableListOf<ItemDraft>()

    /** Really saves the item. The key is the trimmed lower-case detail (a file: its source), without the real normalising. */
    override suspend fun saveItem(draft: ItemDraft): SaveResult {
        savedItems += draft
        val (scheme, folder) = when (draft.kind) {
            LinkKind.PHONE -> "tel:" to "Phone numbers"
            LinkKind.EMAIL -> "mailto:" to "Emails"
            LinkKind.MAP -> "geo:0,0?q=" to "Maps"
            LinkKind.FILE -> "kept:" to "Files"
            LinkKind.LINK -> return SaveResult.Failed(Failure.UNSUPPORTED)
        }
        val url = scheme + (draft.fileSource ?: draft.detail).trim().lowercase()
        links.findByKey(url)?.let { return SaveResult.AlreadySaved(it.id, it.title) }
        val time = now()
        val item = LinkItem(
            url = url, canonicalKey = url, title = draft.title, domain = "", category = LinkCategory.WEBSITE,
            folderPath = folder, createdAt = time, updatedAt = time, kind = draft.kind, detail = draft.detail,
        ).withExtras(SaveExtras(tags = draft.tags), links.observeAll().first().flatMap { it.allFolderPaths }, time)
        return SaveResult.Saved(links.save(item).id)
    }
}

/** Copies nothing. Answers [result], or a small made-up PDF. */
class FakeFileKeeper : FileKeeper {
    var result: Outcome<KeptFile>? = null
    val kept = mutableListOf<String>()
    val deleted = mutableListOf<String>()

    override suspend fun keep(source: String): Outcome<KeptFile> {
        kept += source
        return result ?: Outcome.Ok(KeptFile("file-${kept.size}", "file.pdf", "application/pdf", 1_000, "sha-$source"))
    }

    override suspend fun delete(id: String) {
        deleted += id
    }

    override fun find(id: String): KeptFileRef? =
        if (id in deleted) null else KeptFileRef("file.pdf", "application/pdf", "content://fake.kept/$id/file.pdf")
}

class FakeLinkOrganizer : LinkOrganizer {
    override val state = MutableStateFlow(OrganizeState())
    val organized = mutableListOf<String?>()
    val sentToAi = mutableListOf<Collection<Long>>()
    var usedAi: Boolean? = null // of the last organizeNew

    override fun organizeNew(folderPath: String?, useAi: Boolean): Boolean {
        usedAi = useAi
        organized += folderPath
        return !state.value.running
    }

    override fun sendToAi(linkIds: Collection<Long>): Boolean {
        sentToAi += linkIds
        return !state.value.running
    }
}

class FakePriceService : PriceService {
    override val state = MutableStateFlow(RefreshState())
    val refreshed = mutableListOf<Collection<Long>?>()
    val shopRanges = mutableListOf<Collection<String>>()

    override fun refresh(linkIds: Collection<Long>?): Boolean {
        refreshed += linkIds
        return !state.value.running
    }

    override fun refreshShopRangesSoon(domains: Collection<String>) {
        shopRanges += domains
    }
}

class FakeCreatorService : CreatorService {
    val refreshed = mutableListOf<Collection<String>?>()
    var addSiteResult: Outcome<Unit> = Outcome.Ok(Unit)
    var photoResult: Outcome<String> = Outcome.Failed(Failure.SITE_BLOCKED)

    override fun refreshSoon(creatorIds: Collection<String>?) {
        refreshed += creatorIds
    }

    override suspend fun addSite(creatorId: String, url: String) = addSiteResult
    override suspend fun fetchProfilePhoto(profileUrl: String) = photoResult
}

class FakeLinkTools : LinkTools {
    var result: Outcome<Int> = Outcome.Ok(0)
    override suspend fun recheckCategories() = result
}

class FakeLinkOpener : LinkOpener {
    val opened = mutableListOf<Pair<String, OpenWith>>()
    val openedItems = mutableListOf<LinkItem>()
    val shared = mutableListOf<String>()
    var result: Outcome<Unit> = Outcome.Ok(Unit)

    override fun open(url: String, with: OpenWith): Outcome<Unit> {
        opened += url to with
        return result
    }

    override fun openItem(link: LinkItem): Outcome<Unit> {
        openedItems += link
        return result
    }

    override fun sharePlain(url: String, title: String?): Outcome<Unit> {
        shared += url
        return result
    }
}
