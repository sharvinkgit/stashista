package com.stashista.core.domain

import com.stashista.core.domain.net.FetchProblem
import com.stashista.core.model.AiItem
import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.CopyResult
import com.stashista.core.model.Failure
import com.stashista.core.model.FileKeeper
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.FolderSource
import com.stashista.core.model.ItemDraft
import com.stashista.core.model.KeptFile
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.LinkMerge
import com.stashista.core.model.LinkPeek
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.LinkTag
import com.stashista.core.model.Outcome
import com.stashista.core.model.PendingLink
import com.stashista.core.model.PendingRepository
import com.stashista.core.model.ProcessingNotice
import com.stashista.core.model.ProcessingState
import com.stashista.core.model.SafeLog
import com.stashista.core.model.SaveExtras
import com.stashista.core.model.SavePipeline
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.SettingsRepository
import com.stashista.core.model.TagSource
import com.stashista.core.model.TextSafety
import com.stashista.core.model.UrlSafety
import com.stashista.core.model.UrlUtils
import com.stashista.core.model.allFolderPaths
import com.stashista.core.model.shelf.Detected
import com.stashista.core.model.shelf.SmartInput
import com.stashista.core.model.shelf.TagNames
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** What one pass over the waiting rows did. */
data class QueueRun(val saved: Int, val alreadySaved: Int, val failed: Int, val waiting: Int, val mostAttempts: Int)

/**
 * The one way a link is saved (PLAN 4.3, PARITY A12 to A22, B01, B08). Phone numbers, emails, places and files go
 * through [saveItem] and are never read or sent to AI. `submit` checks the address and duplicates and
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
    private val files: FileKeeper? = null, // null = files cannot be saved
) : SavePipeline {

    private val _state = MutableStateFlow(ProcessingState())
    override val state: StateFlow<ProcessingState> = _state.asStateFlow()

    private val submitLock = Mutex()

    /** Held while a waiting row becomes a link, and by [cancel] and [addExtras], so neither falls between the two. */
    private val finishLock = Mutex()

    /** Queued address to the link it created (a short link is stored under another address). Guarded by [finishLock]. */
    private val created = LinkedHashMap<String, Long>()

    /** Pages [peek] read lately, so the worker does not read again what [peek] just read. */
    private val pages = LinkedHashMap<String, Pair<Long, ScrapeResult>>()
    private val running = AtomicBoolean(false)
    private val noticeIds = AtomicLong()
    private val syncLock = Any()
    private var lastSyncAt: Long? = null

    @Volatile
    private var manualRun = false

    /**
     * The address [submit] stores for [text]; null when it holds no web link, or is an email, phone number or street
     * address (`extractUrl` alone would read "john.doe@x.com" as the site "john.doe").
     */
    private fun webUrl(text: String): String? {
        if (SmartInput.detect(text).firstOrNull() is Detected.Item) return null
        val found = UrlUtils.extractUrl(text) ?: return null
        val url = UrlUtils.normalizeUrl(found)?.let { UrlSafety.parse(it)?.url } ?: return null
        // A map link is only ever read over https.
        return if (webKind(url) == LinkKind.MAP && url.startsWith("http://")) "https://" + url.substring(7) else url
    }

    override suspend fun submit(request: SaveRequest): SaveResult {
        val url = webUrl(request.url) ?: return SaveResult.NotALink
        val key = CanonicalKeys.keyOf(url)
        if (key.isEmpty()) return SaveResult.NotALink
        val folder = request.folderPath?.let(FolderNormalizer::normalizePath)?.takeIf { it.isNotBlank() }
        val result = submitLock.withLock { // two shares of one link at once: one row
            when (val verdict = guard.check(url, key)) {
                is DuplicateGuard.Verdict.Saved -> SaveResult.AlreadySaved(verdict.linkId, verdict.title)
                DuplicateGuard.Verdict.Waiting -> {
                    if (request.extras != SaveExtras()) pending.addExtras(url, request.extras)
                    SaveResult.AlreadyWaiting
                }
                DuplicateGuard.Verdict.New -> try {
                    finishLock.withLock {
                        pending.add(url, LinkDetails.cleanUserTitle(request.title), folder)
                        if (request.extras != SaveExtras()) pending.addExtras(url, request.extras)
                    }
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
                    Step.Cancelled -> Unit
                }
            }
            val rows = pending.observeAll().first()
            val notice = when {
                tried.isEmpty() -> if (announceEmpty) ProcessingNotice.Done(nextId(), 0, rows.size) else null
                saved + already + failed == 0 -> null // every row was undone while it was read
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
        data object Cancelled : Step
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
        var savedId = 0L
        val step = finishLock.withLock {
            val row = pending.observeAll().first().find { it.id == item.id } ?: return Step.Cancelled
            val existing = links.findByKey(key) ?: links.findByUrl(url) ?: if (queued != url) links.findByUrl(queued) else null
            if (existing != null) {
                val ours = page?.let { LinkDetails.refreshed(existing, it, now()) } ?: existing
                val stored = links.mutate(existing.id) { current -> LinkMerge.threeWay(existing, ours, current) }
                if (stored != null) {
                    // `save` puts the choices made while saving on the row and drops the waiting row in one step.
                    if (row.extras == SaveExtras()) pending.remove(item.id) else links.save(stored, finishedPendingId = item.id)
                    guard.remember(stored.canonicalKey, stored.id)
                    return Step.Merged(stored.title)
                }
                // Deleted while we read the page: the user queued it, so it is saved again (PARITY A22).
            }
            val userTitle = LinkDetails.cleanUserTitle(item.title)
            val link = LinkDetails.fresh(url, page, userTitle, item.folderPath, now(), isMap = webKind(queued) == LinkKind.MAP)
            val saved = links.save(link, finishedPendingId = item.id, forAi = aiItemFor(link, page, userTitle != null))
            guard.remember(link.canonicalKey, saved.id)
            if (saved.isNew) {
                created[item.url] = saved.id
                if (created.size > MAX_REMEMBERED) created.remove(created.keys.first())
            }
            savedId = saved.id
            Step.Saved
        }
        try {
            afterSave(savedId, page)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLog.w("save", "after-save step failed")
        }
        return step
    }

    private suspend fun aiItemFor(link: LinkItem, page: ScrapeResult?, userTitle: Boolean): AiItem? {
        if (!link.mayBeRead() || link.userSorted || link.isImage) return null // the user chose the folder; pictures are never sorted by AI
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

    private fun recentPage(url: String): ScrapeResult? = synchronized(pages) {
        pages[url]?.takeIf { clock() - it.first < PAGE_KEPT_MS }?.second
    }

    private fun keepPage(url: String, page: ScrapeResult) = synchronized(pages) {
        pages.remove(url)
        pages[url] = clock() to page
        if (pages.size > MAX_PAGES_KEPT) pages.remove(pages.keys.first())
    }

    /** One page read, one request per host at a time, and a pause for the host after 429 or 403. */
    private suspend fun scrape(url: String, useKept: Boolean = true, keep: Boolean = false): Read {
        if (useKept) recentPage(url)?.let { return Read.Page(it) }
        val host = UrlUtils.hostOf(url).orEmpty()
        val outcome = throttle.run(host) {
            // Looked up again: a peek may have read the page while we waited for the host. It is kept while the host is
            // still ours, so whoever waits next finds it.
            (if (useKept) recentPage(url)?.let { ScrapeOutcome.Read(it) } else null)
                ?: scraper.scrape(url).also { if (keep && it is ScrapeOutcome.Read && it.status != 429 && (it.status ?: 0) < 500) keepPage(url, it.result) }
        } ?: return Read.Retry(Failure.SITE_BLOCKED)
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

    override suspend fun peek(url: String): Outcome<LinkPeek> {
        val target = webUrl(url) ?: return Outcome.Failed(Failure.INVALID_LINK)
        val read = withTimeoutOrNull(PEEK_TIMEOUT_MS) { scrape(target, keep = true) } ?: return Outcome.Failed(Failure.TIMEOUT)
        return when (read) {
            is Read.Retry -> Outcome.Failed(read.reason)
            Read.None -> Outcome.Failed(Failure.SITE_BLOCKED)
            is Read.Page -> Outcome.Ok(LinkDetails.peek(target, read.result))
        }
    }

    override suspend fun reprocess(id: Long): Outcome<Unit> {
        val link = links.get(id) ?: return Outcome.Failed(Failure.NOT_FOUND)
        if (!link.mayBeRead()) return Outcome.Failed(Failure.UNSUPPORTED)
        return when (val read = scrape(link.url, useKept = false)) {
            is Read.Retry -> Outcome.Failed(read.reason)
            Read.None -> Outcome.Failed(Failure.SITE_BLOCKED)
            is Read.Page -> {
                val ours = LinkDetails.refreshed(link, read.result, now())
                val stored = links.mutate(id) { current -> LinkMerge.threeWay(link, ours, current) }
                if (stored == null) Outcome.Failed(Failure.NOT_FOUND) else Outcome.Ok(Unit)
            }
        }
    }

    override suspend fun cancel(url: String, since: Long): Boolean = finishLock.withLock {
        val web = webUrl(url)
        val address = web ?: url
        val row = pending.observeAll().first().find { it.url == address && it.addedAt >= since }
        if (row != null) {
            pending.remove(row.id)
            return true
        }
        val link = linkFor(web, address)?.takeIf { it.createdAt >= since } ?: return false
        created.remove(address)
        links.delete(listOf(link.id))
        links.purgeRemoved(listOf(link.id)) // an undone save never shows in Recently removed
        true
    }

    override suspend fun addExtras(url: String, since: Long, extras: SaveExtras): Boolean = finishLock.withLock {
        val web = webUrl(url)
        val address = web ?: url
        if (pending.addExtras(address, extras)) return true
        val link = linkFor(web, address)?.takeIf { it.createdAt >= since } ?: return false
        val folders = knownFolders()
        links.mutate(link.id) { it.chosen(extras, folders) } != null
    }

    private suspend fun linkFor(web: String?, address: String): LinkItem? =
        web?.let { links.findByKey(CanonicalKeys.keyOf(it)) }
            ?: links.findByUrl(address)
            ?: created[address]?.let { links.get(it) }

    // shortcut: only folders that hold a link are reused for a tag; an empty folder of the same name deeper down is not found.
    private suspend fun knownFolders(): List<String> = links.observeAll().first().flatMap { it.allFolderPaths }

    /** The same rules `links.save` uses for choices made while saving: the tags do not set `userSorted`. */
    private fun LinkItem.chosen(extras: SaveExtras, folders: Collection<String>): LinkItem {
        val newCategory = extras.category ?: category
        val placed = copy(
            creatorName = extras.creatorName ?: creatorName,
            price = extras.price ?: price,
            priceApprox = priceApprox && extras.price == null,
            brand = extras.brand ?: brand,
            category = newCategory,
            categoryLocked = categoryLocked || extras.category != null,
            folderPath = if (newCategory == category || userSorted) folderPath else FolderNormalizer.categoryDefault(newCategory, socialApp),
        )
        val have = TagNames.of(placed)
        val time = now()
        return placed.copy(
            tags = placed.tags + extras.tags
                .filter { tag -> tag.isNotBlank() && have.none { it.equals(tag.trim(), ignoreCase = true) } }
                .map { LinkTag(TagNames.pathFor(placed, it, folders), TagSource.USER, time) },
        )
    }

    /** What the database keeps for a [ItemDraft] (REDESIGN 5.1). */
    private class Item(val url: String, val key: String, val detail: String, val folder: String)

    override suspend fun saveItem(draft: ItemDraft): SaveResult {
        val text = TextSafety.clean(draft.detail, MAX_DETAIL)
        var kept: KeptFile? = null
        val item = when (draft.kind) {
            LinkKind.PHONE -> {
                var digits = text.filter { it in '0'..'9' }
                if (!PHONE.matches(text) || digits.length !in 3..20) return SaveResult.Failed(Failure.INVALID_LINK)
                val url = "tel:" + (if (text.startsWith("+")) "+" else "") + digits
                if (digits.length == 12 && digits.startsWith("91") || digits.length == 11 && digits.startsWith("0")) {
                    digits = digits.takeLast(10)
                }
                Item(url, "tel:$digits", text, "Phone numbers")
            }
            LinkKind.EMAIL -> {
                if (!EMAIL.matches(text)) return SaveResult.Failed(Failure.INVALID_LINK)
                Item("mailto:" + text.replace("%", "%25"), "mailto:" + text.lowercase(Locale.ROOT), text, "Emails")
            }
            LinkKind.MAP -> {
                if (text.isEmpty()) return SaveResult.Failed(Failure.INVALID_LINK)
                val query = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
                Item("geo:0,0?q=$query", "geo:" + text.lowercase(Locale.ROOT).replace(SPACES, " "), text, "Maps")
            }
            LinkKind.FILE -> {
                val source = draft.fileSource?.takeIf { it.startsWith("content://") } ?: return SaveResult.Failed(Failure.INVALID_LINK)
                val keeper = files ?: return SaveResult.Failed(Failure.UNSUPPORTED)
                val file = when (val out = keeper.keep(source)) {
                    is Outcome.Failed -> return SaveResult.Failed(out.reason)
                    is Outcome.Ok -> out.value
                }
                kept = file
                Item("kept:${file.id}", "kept:${file.sha256}", fileDetail(file), "Files")
            }
            LinkKind.LINK -> return SaveResult.Failed(Failure.UNSUPPORTED) // web links go through submit
        }
        var stored = false
        try {
            return submitLock.withLock {
                links.findByKey(item.key)?.let { return SaveResult.AlreadySaved(it.id, it.title) }
                val time = now()
                val title = TextSafety.clean(draft.title, LinkDetails.MAX_USER_TITLE)
                    .ifEmpty { TextSafety.clean(kept?.name, LinkDetails.MAX_USER_TITLE) }.ifEmpty { item.detail }
                val link = LinkItem(
                    url = item.url, canonicalKey = item.key, title = title, domain = "", category = LinkCategory.WEBSITE,
                    folderPath = item.folder, createdAt = time, updatedAt = time, kind = draft.kind, detail = item.detail,
                )
                val saved = links.save(link.chosen(SaveExtras(tags = draft.tags), knownFolders()))
                stored = true
                guard.remember(item.key, saved.id)
                SaveResult.Saved(saved.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLog.w("save", "item write failed")
            return SaveResult.Failed(Failure.STORAGE)
        } finally {
            // A file that did not become a row is not kept.
            if (!stored) kept?.let { withContext(NonCancellable) { files?.delete(it.id) } }
        }
    }

    /** "PDF, 2 MB". */
    private fun fileDetail(file: KeptFile): String {
        val type = file.name.substringAfterLast('.', "").takeIf { it.length in 1..5 && it.all(Char::isLetterOrDigit) }
            ?.uppercase(Locale.ROOT) ?: "File"
        val size = if (file.size < 1024 * 1024) "${maxOf(1, file.size / 1024)} KB" else "${file.size / (1024 * 1024)} MB"
        return "$type, $size"
    }

    override suspend fun copyIntoLibrary(source: FolderSource, linkIds: Set<Long>, folderPath: String?): CopyResult {
        val folder = folderPath?.let(FolderNormalizer::normalizePath)?.takeIf { it.isNotBlank() }
        val time = now()
        val rows = source.observeLinks(null).first().filter { it.id in linkIds }.mapNotNull { row ->
            // The rows came from another person: the address is checked again and the key is made here, not trusted.
            val url = UrlSafety.parse(row.url)?.url ?: return@mapNotNull null
            val key = CanonicalKeys.keyOf(url).ifEmpty { return@mapNotNull null }
            val kind = webKind(url) // the sender's kind is not trusted
            row.copy(
                id = 0, url = url, canonicalKey = key,
                kind = kind, detail = "", favourite = false, seenAt = null,
                folderPath = folder ?: if (kind == LinkKind.MAP) MAPS_FOLDER else Classifier.defaultFolder(row.category, url),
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
        const val PEEK_TIMEOUT_MS = 10_000L
        const val PAGE_KEPT_MS = 10 * 60_000L
        const val MAX_PAGES_KEPT = 50 // the most links one paste saves
        const val MAX_REMEMBERED = 100
        const val MAX_DETAIL = 500
        val PHONE = Regex("""[0-9+ ()./-]+""")
        val EMAIL = Regex("""[\p{L}\p{N}._%+-]+@[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)+""")
        val SPACES = Regex("""\s+""")
    }
}
