package com.stashista.core.domain

import com.stashista.core.domain.net.FetchProblem
import com.stashista.core.model.AiItem
import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.CopyResult
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.FolderSource
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkMerge
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.Outcome
import com.stashista.core.model.PendingLink
import com.stashista.core.model.PendingRepository
import com.stashista.core.model.ProcessingNotice
import com.stashista.core.model.ProcessingState
import com.stashista.core.model.SafeLog
import com.stashista.core.model.SavePipeline
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.SettingsRepository
import com.stashista.core.model.UrlSafety
import com.stashista.core.model.UrlUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** What one pass over the waiting rows did. */
data class QueueRun(val saved: Int, val alreadySaved: Int, val failed: Int, val waiting: Int, val mostAttempts: Int)

/**
 * The one way a link is saved (PLAN 4.3, PARITY A12 to A22, B01, B08). `submit` checks the address and duplicates and
 * writes the queue row before it returns; [runQueue] (run by [PendingWorker] or Sync) turns rows into links.
 *
 * AI is never called here. When the rules leave a gap and AI is on ([aiReady] true) the link is queued for AI in the same
 * transaction that saves it. Slow page reads never overwrite edits: an existing row is changed with `mutate` and
 * `LinkMerge.threeWay`.
 */
class DefaultSavePipeline(
    private val links: LinkRepository,
    private val pending: PendingRepository,
    private val scraper: Scraper,
    private val throttle: HostThrottle,
    private val settings: SettingsRepository,
    private val scheduler: SaveScheduler,
    private val guard: DuplicateGuard = DuplicateGuard(links, pending),
    private val aiReady: suspend () -> Boolean = { false },
    /** Runs after a new link is stored (the app passes `CreatorResolver.resolveForLink`, as v1.2 did). A failure never undoes the save. */
    private val afterSave: suspend (linkId: Long, page: ScrapeResult?) -> Unit = { _, _ -> },
    private val now: () -> Long = System::currentTimeMillis,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) : SavePipeline {

    private val _state = MutableStateFlow(ProcessingState())
    override val state: StateFlow<ProcessingState> = _state.asStateFlow()

    private val submitLock = Mutex()
    private val running = AtomicBoolean(false)
    private val noticeIds = AtomicLong()
    private val syncLock = Any()
    private var lastSyncAt: Long? = null

    @Volatile
    private var manualRun = false

    override suspend fun submit(request: SaveRequest): SaveResult {
        val text = UrlUtils.extractUrl(request.url) ?: return SaveResult.NotALink
        val url = UrlUtils.normalizeUrl(text)?.let { UrlSafety.parse(it)?.url } ?: return SaveResult.NotALink
        val key = CanonicalKeys.keyOf(url)
        if (key.isEmpty()) return SaveResult.NotALink
        val folder = request.folderPath?.let(FolderNormalizer::normalizePath)?.takeIf { it.isNotBlank() }
        val result = submitLock.withLock { // two shares of one link at once: one row
            when (val verdict = guard.check(url, key)) {
                is DuplicateGuard.Verdict.Saved -> SaveResult.AlreadySaved(verdict.linkId, verdict.title)
                DuplicateGuard.Verdict.Waiting -> SaveResult.AlreadyWaiting
                DuplicateGuard.Verdict.New -> try {
                    pending.add(url, LinkDetails.cleanUserTitle(request.title), folder)
                    SaveResult.Queued
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    SafeLog.w("save", "queue write failed")
                    SaveResult.Failed(Failure.STORAGE)
                }
            }
        }
        if (result == SaveResult.Queued) scheduler.startWorker()
        return result
    }

    override fun processNow(): Boolean {
        val at = clock()
        synchronized(syncLock) {
            val last = lastSyncAt
            lastSyncAt = at
            if (last != null && at - last < SYNC_DEBOUNCE_MS) return false
        }
        if (running.get()) return false
        manualRun = true
        scheduler.startWorker()
        return true
    }

    /**
     * Tries each waiting row once, oldest first. Rows added meanwhile are picked up. Null when a run is already going.
     * Never throws except for cancellation: a failure marks its row and the run goes on.
     */
    suspend fun runQueue(): QueueRun? {
        if (!running.compareAndSet(false, true)) return null
        val announceEmpty = manualRun
        manualRun = false
        val tried = HashSet<Long>()
        var saved = 0
        var already = 0
        var failed = 0
        var lastTitle = ""
        var lastFailure: Failure? = null
        try {
            while (true) {
                val item = pending.next(tried) ?: break
                tried += item.id
                val total = tried.size + pending.observeAll().first().count { it.id !in tried }
                _state.value = ProcessingState(running = true, current = tried.size, total = total, notice = _state.value.notice)
                when (val step = processOne(item)) {
                    is Step.Saved -> saved++
                    is Step.Merged -> {
                        already++
                        lastTitle = step.title
                    }
                    is Step.Failed -> {
                        failed++
                        lastFailure = step.reason
                    }
                }
            }
            val rows = pending.observeAll().first()
            val notice = when {
                tried.isEmpty() -> if (announceEmpty) ProcessingNotice.Done(nextId(), 0, rows.size) else null
                saved == 0 && already == 1 && failed == 0 -> ProcessingNotice.AlreadySaved(nextId(), lastTitle)
                saved + already == 0 && lastFailure != null -> ProcessingNotice.Stopped(nextId(), lastFailure)
                else -> ProcessingNotice.Done(nextId(), saved + already, rows.size)
            }
            _state.value = ProcessingState(running = false, current = tried.size, total = tried.size, notice = notice ?: _state.value.notice)
            return QueueRun(saved, already, failed, rows.size, rows.maxOfOrNull { it.attempts } ?: 0)
        } finally {
            running.set(false)
            _state.value = _state.value.copy(running = false)
        }
    }

    private fun nextId() = noticeIds.incrementAndGet()

    private sealed interface Step {
        data object Saved : Step
        data class Merged(val title: String) : Step
        data class Failed(val reason: Failure) : Step
    }

    private suspend fun processOne(item: PendingLink): Step = try {
        process(item).also { if (it is Step.Failed) pending.markFailed(item.id, it.reason) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        SafeLog.w("save", "processing failed")
        try {
            pending.markFailed(item.id, Failure.STORAGE)
        } catch (inner: CancellationException) {
            throw inner
        } catch (inner: Exception) {
            // The row stays as it is.
        }
        Step.Failed(Failure.STORAGE)
    }

    private suspend fun process(item: PendingLink): Step {
        val queued = UrlUtils.normalizeUrl(item.url)?.let { UrlSafety.parse(it)?.url } ?: return Step.Failed(Failure.INVALID_LINK)
        val page = when (val read = scrape(queued)) {
            is Read.Page -> read.result
            is Read.Retry -> return Step.Failed(read.reason)
            Read.None -> null // the page cannot be read (blocked, wrong type, local address): the link is saved without details
        }
        val url = ShareLinks.storedUrl(queued, page?.finalUrl)
            .let { UrlSafety.parse(it)?.url ?: queued } // the destination comes from a page: check it like any received link
        val key = CanonicalKeys.keyOf(url).ifEmpty { CanonicalKeys.keyOf(queued) }
        if (key.isEmpty()) return Step.Failed(Failure.INVALID_LINK)
        val existing = links.findByKey(key) ?: links.findByUrl(url) ?: if (queued != url) links.findByUrl(queued) else null
        if (existing != null) {
            val ours = page?.let { LinkDetails.refreshed(existing, it, now()) } ?: existing
            val stored = links.mutate(existing.id) { current -> LinkMerge.threeWay(existing, ours, current) }
            if (stored != null) {
                pending.remove(item.id)
                guard.remember(stored.canonicalKey, stored.id)
                return Step.Merged(stored.title)
            }
            // Deleted while we read the page: the user queued it, so it is saved again (PARITY A22).
        }
        val link = LinkDetails.fresh(url, page, LinkDetails.cleanUserTitle(item.title), item.folderPath, now())
        val saved = links.save(link, finishedPendingId = item.id, forAi = aiItemFor(link, page, userTitle = LinkDetails.cleanUserTitle(item.title) != null))
        guard.remember(link.canonicalKey, saved.id)
        try {
            afterSave(saved.id, page)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLog.w("save", "after-save step failed")
        }
        return Step.Saved
    }

    private suspend fun aiItemFor(link: LinkItem, page: ScrapeResult?, userTitle: Boolean): AiItem? {
        if (link.userSorted || link.isImage) return null // the user chose the folder; pictures are never sorted by AI
        val s = settings.settings.value ?: return null
        val isReel = UrlUtils.isInstagramReel(link.url)
        if (!s.aiOn || !(s.aiAutoSort || isReel && s.aiSortReels) || !aiReady()) return null
        return AiItem(
            linkId = 0, // set by the repository
            canonicalKey = link.canonicalKey,
            url = link.url.substringBefore('#').substringBefore('?'),
            title = link.title,
            description = link.description,
            text = page?.pageText.orEmpty(),
            category = link.category,
            folders = listOf(link.folderPath),
            isReel = isReel,
            wantsShopRange = link.category == LinkCategory.PRODUCT,
            wantsCreator = link.category == LinkCategory.SOCIAL,
            userTitle = userTitle,
        )
    }

    private sealed interface Read {
        data class Page(val result: ScrapeResult) : Read
        data class Retry(val reason: Failure) : Read
        data object None : Read
    }

    /** One page read, one request per host at a time, and a pause for the host after 429 or 403. */
    private suspend fun scrape(url: String): Read {
        val host = UrlUtils.hostOf(url).orEmpty()
        val outcome = throttle.run(host) { scraper.scrape(url) } ?: return Read.Retry(Failure.SITE_BLOCKED)
        return when (outcome) {
            is ScrapeOutcome.Read -> {
                val status = outcome.status
                if (status == 429 || status == 403) throttle.block(host, HOST_PAUSE_MS)
                if (status == 429 || (status ?: 0) >= 500) Read.Retry(Failure.SITE_BLOCKED) else Read.Page(outcome.result)
            }
            is ScrapeOutcome.Failed -> {
                val f = outcome.failed
                if (f.status == 429 || f.status == 403) throttle.block(host, HOST_PAUSE_MS)
                val temporary = f.problem == FetchProblem.OFFLINE || f.problem == FetchProblem.TIMEOUT ||
                    f.problem == FetchProblem.HTTP_STATUS && (f.status == 429 || (f.status ?: 0) >= 500)
                if (temporary) Read.Retry(f.problem.failure) else Read.None
            }
        }
    }

    override suspend fun reprocess(id: Long): Outcome<Unit> {
        val link = links.get(id) ?: return Outcome.Failed(Failure.NOT_FOUND)
        return when (val read = scrape(link.url)) {
            is Read.Retry -> Outcome.Failed(read.reason)
            Read.None -> Outcome.Failed(Failure.SITE_BLOCKED)
            is Read.Page -> {
                val ours = LinkDetails.refreshed(link, read.result, now())
                val stored = links.mutate(id) { current -> LinkMerge.threeWay(link, ours, current) }
                if (stored == null) Outcome.Failed(Failure.NOT_FOUND) else Outcome.Ok(Unit)
            }
        }
    }

    // shortcut: not built yet, nothing is undone; P4-11a implements it before the Undo button exists (P4-11).
    override suspend fun cancel(url: String, since: Long): Boolean = false

    override suspend fun copyIntoLibrary(source: FolderSource, linkIds: Set<Long>, folderPath: String?): CopyResult {
        val folder = folderPath?.let(FolderNormalizer::normalizePath)?.takeIf { it.isNotBlank() }
        val time = now()
        val rows = source.observeLinks(null).first().filter { it.id in linkIds }.mapNotNull { row ->
            // The rows came from another person: the address is checked again and the key is made here, not trusted.
            val url = UrlSafety.parse(row.url)?.url ?: return@mapNotNull null
            val key = CanonicalKeys.keyOf(url).ifEmpty { return@mapNotNull null }
            row.copy(
                id = 0, url = url, canonicalKey = key,
                folderPath = folder ?: Classifier.defaultFolder(row.category, url),
                tags = emptyList(), userSorted = folder != null, categoryLocked = false, titleLocked = false,
                inCart = false, isOrder = false, orderedAt = null, aiSortedAt = null, creatorId = null,
                createdAt = time, updatedAt = time,
            )
        }
        var added = 0
        var already = 0
        val ids = LinkedHashSet<Long>()
        for (chunk in rows.chunked(MAX_COPY_BATCH)) {
            val r = links.addNew(chunk)
            added += r.added
            already += r.alreadySaved
            ids += r.linkIds
        }
        return CopyResult(added, already, ids.toList())
    }

    private companion object {
        const val SYNC_DEBOUNCE_MS = 800L
        const val HOST_PAUSE_MS = 5 * 60_000L
        const val MAX_COPY_BATCH = 500
    }
}
