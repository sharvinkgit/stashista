package com.stashista.core.model.fake

import com.stashista.core.model.CopyResult
import com.stashista.core.model.CreatorService
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderSource
import com.stashista.core.model.LinkOpener
import com.stashista.core.model.LinkOrganizer
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.LinkTools
import com.stashista.core.model.OpenWith
import com.stashista.core.model.OrganizeState
import com.stashista.core.model.Outcome
import com.stashista.core.model.PendingRepository
import com.stashista.core.model.PriceService
import com.stashista.core.model.ProcessingState
import com.stashista.core.model.RefreshState
import com.stashista.core.model.SavePipeline
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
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
        if (result == SaveResult.Queued) pending.add(request.url, request.title, request.folderPath)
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
}

class FakeLinkOrganizer : LinkOrganizer {
    override val state = MutableStateFlow(OrganizeState())
    val organized = mutableListOf<String?>()
    val sentToAi = mutableListOf<Collection<Long>>()

    override fun organizeNew(folderPath: String?): Boolean {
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
    val shared = mutableListOf<String>()
    var result: Outcome<Unit> = Outcome.Ok(Unit)

    override fun open(url: String, with: OpenWith): Outcome<Unit> {
        opened += url to with
        return result
    }

    override fun sharePlain(url: String, title: String?): Outcome<Unit> {
        shared += url
        return result
    }
}
