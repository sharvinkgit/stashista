package com.stashista.app

import android.content.Context
import androidx.core.content.FileProvider
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.stashista.core.data.AppFileKeeper
import com.stashista.core.data.DataFolderSources
import com.stashista.core.data.DataShredTarget
import com.stashista.core.data.DeletedKeys
import com.stashista.core.data.SqliteProfileRepository
import com.stashista.core.data.LibraryFolderSource
import com.stashista.core.data.SqliteCreatorRepository
import com.stashista.core.data.SqliteFolderRepository
import com.stashista.core.data.SqliteHistoryRepository
import com.stashista.core.data.SqliteLinkRepository
import com.stashista.core.ai.DefaultAiJobs
import com.stashista.core.ai.OpenAiCompatibleProvider
import com.stashista.core.data.SqlitePendingRepository
import com.stashista.core.data.SqliteAiKeyRepository
import com.stashista.core.data.SqliteAiStore
import com.stashista.core.data.SqliteBackupContent
import com.stashista.core.data.SqlitePersonalDetailsRepository
import com.stashista.core.data.SqliteSettingsRepository
import com.stashista.core.data.SqliteSitePriceRepository
import com.stashista.core.data.StashistaDatabase
import com.stashista.core.domain.AndroidLinkLauncher
import com.stashista.core.domain.CreatorResolver
import com.stashista.core.domain.AiQueueWorker
import com.stashista.core.domain.DefaultCreatorService
import com.stashista.core.domain.DefaultLinkOpener
import com.stashista.core.domain.DefaultLinkOrganizer
import com.stashista.core.domain.DefaultPriceService
import com.stashista.core.domain.DefaultSavePipeline
import com.stashista.core.domain.HostThrottle
import com.stashista.core.domain.PendingWorker
import com.stashista.core.domain.PriceRefresher
import com.stashista.core.domain.Reclassifier
import com.stashista.core.domain.SitePrices
import com.stashista.core.domain.Scraper
import com.stashista.core.domain.net.GuardedHttp
import com.stashista.core.model.AiJob
import com.stashista.core.model.AppServices
import com.stashista.core.model.KeyState
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SafeLog
import com.stashista.core.model.ShredPart
import com.stashista.core.model.ShredResult
import com.stashista.core.model.ShredTarget
import com.stashista.core.security.AndroidPhotoSanitizer
import com.stashista.core.security.AndroidShredService
import com.stashista.core.security.FileBackupService
import com.stashista.core.security.FolderShredTarget
import com.stashista.core.security.KeystoreSecretStore
import com.stashista.core.share.DefaultImportInbox
import com.stashista.core.share.DefaultLinkPayloadCodec
import com.stashista.core.share.DefaultPlainLinks
import com.stashista.core.share.DefaultSharePlanner
import com.stashista.core.share.DefaultStashistaFileReader
import com.stashista.core.share.previewSource
import com.stashista.core.ui.shell.ToastMessage
import com.stashista.feature.browser.WebShredTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Builds every service once (PLAN section 3). Nothing here touches the disk on the calling thread: the database opens on
 * first use, on its own threads. [scope] belongs to the app and lives as long as the process; jobs that change data run in
 * [work], which an erase stops and starts again.
 */
class AppContainer(
    context: Context,
    aiProvider: com.stashista.core.model.AiProvider? = null, // tests only: a counting provider instead of the real ones, and no built-in keys
    private val secretStore: com.stashista.core.model.SecretStore = KeystoreSecretStore(),
    private val closeApp: () -> Unit = { android.os.Process.killProcess(android.os.Process.myPid()) },
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Set by the screen while it is shown: opens a safe link in the in-app browser. Null when no screen is up. */
    @Volatile
    var browserOpener: ((String) -> Boolean)? = null

    private val appContext = context.applicationContext
    private val database = StashistaDatabase(context, held = true) // released in init
    private val deleted = DeletedKeys()
    private val folders = SqliteFolderRepository(database, deleted)
    private val files = AppFileKeeper(appContext)
    private val links = SqliteLinkRepository(database, scope, files, deleted)
    private val pending = SqlitePendingRepository(database)
    private val creators = SqliteCreatorRepository(database)
    private val settings = SqliteSettingsRepository(database, scope)

    private val http = GuardedHttp()
    private val throttle = HostThrottle()
    private val scraper = Scraper(http)
    private val creatorResolver = CreatorResolver(work, http, creators, links, throttle)
    private val scheduler = WorkSaveScheduler(appContext, work)
    private val sitePriceRepo = SqliteSitePriceRepository(database)
    private val shopRanges = SitePrices(work, http, links, sitePriceRepo, throttle)
    private val librarySource = LibraryFolderSource(database, links)

    /** Profile pictures. Built from a string, so asking for it never touches the disk. */
    val photosDir = File(appContext.applicationInfo.dataDir, "files/profile_photos")
    private val profiles = SqliteProfileRepository(database, { photosDir })

    // Folders are functions: asking Android for them touches the disk. `cache/import` is used for nothing else.
    private val importDir = { File(appContext.cacheDir, "import") }
    private val shareOutDir = { File(appContext.cacheDir, "share_out") }
    private val creatorPhotosDir = { File(appContext.cacheDir, "profile_photos") }
    private val inbox = DefaultImportInbox(appContext, DefaultStashistaFileReader(importDir), importDir)
    private val sources = DataFolderSources(librarySource, database, links) { previewSource(inbox, it) }
    private val planner = DefaultSharePlanner(
        sources, profiles, settings,
        outDir = shareOutDir,
        toContentUri = { FileProvider.getUriForFile(appContext, shareAuthority(appContext), it).toString() },
        photos = { photosDir },
    )

    // Built on first use: OkHttp sets up TLS when it is built, which must not happen on the main thread at start.
    private val aiClient = okhttp3.Call.Factory { request -> aiHttp.newCall(request) }
    private val aiHttp by lazy { PinnedAiClient.create() }
    private val aiKeys = SqliteAiKeyRepository(database, secretStore)
    private val aiStore = SqliteAiStore(database)
    private val aiJobs = DefaultAiJobs(
        aiProvider ?: OpenAiCompatibleProvider(aiClient), aiKeys, aiStore, settings,
        builtInKeys = if (aiProvider == null) builtInAiKeys() else emptyList(),
        notes = PrefsAiNotes(appContext),
        providerOf = { key -> aiProvider ?: OpenAiCompatibleProvider(aiClient, key) },
    )

    private val pipeline = DefaultSavePipeline(
        links, pending, scraper, throttle, settings, scheduler,
        files = files,
        aiReady = { aiJobs.ready.first() },
        afterSave = { id, page -> creatorResolver.resolveForLink(id, page) }, // v1.2 did this on save (PARITY I02)
    )
    private val waitingPipeline = WaitingPipeline(pipeline)
    private val pendingWorker = PendingWorker(pipeline, scheduler, AiQueueWorker(aiStore, aiJobs, links, folders, sitePrices = sitePriceRepo, creators = creators)) // one queue worker only

    /** Pictures load through the same guarded client as pages (SECURITY_PLAN 9). */
    val imageLoader: ImageLoader by lazy {
        ImageLoader.Builder(appContext)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { http.imageCallFactory() })) }
            .build()
    }

    private val backup = FileBackupService(
        appContext, SqliteBackupContent(database, secretStore, files, { photosDir }, deleted), settings, onImported = scheduler::startWorker,
    )
    private val web = WebShredTarget(appContext)

    /** Everyone who owns data. The database is first: its gate closes before the jobs stop and opens before they start. */
    internal val shredTargets: List<ShredTarget> = listOf(
        DataShredTarget(database, files, { photosDir }, deleted),
        backup,
        PictureShredTarget { imageLoader },
        FolderShredTarget(setOf(ShredPart.LINKS, ShredPart.PROFILES), shareOutDir, importDir),
        FolderShredTarget(setOf(ShredPart.PROFILES), creatorPhotosDir, { File(appContext.cacheDir, "photo_clean") }),
        web,
        WorkShredTarget(appContext, work) { if (started.get() && ready.isCompleted) startWork() },
    )
    private val shred = AndroidShredService(appContext, secretStore, shredTargets, ::endApp)

    /** What an erase that was cut off could not remove at this start. The screen shows it, then calls [eraseSettled]. */
    val leftToErase = MutableStateFlow(emptySet<ShredPart>())

    fun eraseSettled() {
        leftToErase.value = emptySet()
        scope.launch { waitingPipeline.started(again = true) }
    }

    val services: AppServices = RealAppServices(
        pending = pending,
        links = links,
        folders = folders,
        creators = creators,
        sitePrices = sitePriceRepo,
        history = SqliteHistoryRepository(database),
        personalDetails = SqlitePersonalDetailsRepository(database, secretStore),
        aiKeys = aiKeys,
        aiStore = aiStore,
        ai = aiJobs,
        settings = settings,
        pipeline = waitingPipeline,
        organizer = DefaultLinkOrganizer(work, links, folders, aiJobs, sitePrices = sitePriceRepo, creators = creators),
        prices = DefaultPriceService(PriceRefresher(work, links, scraper, throttle, aiJobs), shopRanges),
        creatorService = DefaultCreatorService(creatorResolver, creators, http, throttle, creatorPhotosDir),
        tools = Reclassifier(links, folders),
        opener = DefaultLinkOpener(
            AndroidLinkLauncher(appContext),
            openInAppBrowser = { browserOpener?.invoke(it) ?: false },
            openLinksInApps = { settings.settings.value?.openLinksInApps ?: true },
            files = files,
        ),
        folderSources = sources,
        profiles = profiles,
        sharing = planner,
        imports = inbox,
        sender = AndroidShareSender(appContext, files),
        plainLinks = DefaultPlainLinks(appContext, links, pending, waitingPipeline, work), // an erase cancels [work]
        backup = backup,
        shred = shred,
        photos = AndroidPhotoSanitizer(appContext, { photosDir }),
        linkCodec = DefaultLinkPayloadCodec(),
    )

    /** Links and files from other apps. */
    val incoming = IncomingBox(appContext, scope, services.pipeline)

    val appLock = AppLock {
        incoming.toast = ToastMessage(appContext.getString(R.string.lock_off), appContext.getString(R.string.card_done)) // a button keeps it up longer
        scope.launch {
            try {
                settings.update { it.copy(appLock = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SafeLog.w("lock", "not switched off") // the next start tries again
            }
        }
    }

    private val started = AtomicBoolean()
    private val ready = Job()

    init {
        scope.launch {
            web.deleteLeftovers()
            // An erase that was cut off is finished first, in every kind of start. Until release() the database answers nobody, so no
            // screen, job or shared link gets in between; a shared link is saved right after it.
            val result = shred.finishInterrupted()
            if (result is ShredResult.Incomplete) leftToErase.value = result.parts else waitingPipeline.started(again = false)
            database.release()
            ready.complete()
        }
    }

    /** One pass of the save queue. An erase stops it, and so does whoever called it. */
    suspend fun runQueue() {
        val run = work.launch { pendingWorker.run() }
        try {
            run.join()
        } finally {
            run.cancel()
        }
    }

    /** The work of an app start, once. [MainActivity] calls it; a share or a background save alone stays light. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch { aiHttp } // TLS set-up happens now, off the main thread, not on the first AI call
        scope.launch {
            ready.join()
            startWork()
        }
    }

    private fun startWork() {
        // AI switched on or a key added: rows that wait for it start now, not after their 6 h wait (PROGRESS P3-04).
        // A working key added later counts too: built-in keys make AI ready from the start, but may all be resting.
        val working = aiKeys.observeAll().map { list -> list.filter { it.enabled && it.state == KeyState.OK }.map { it.id }.toSet() }
        work.launch { combine(aiJobs.ready, working, ::Pair).distinctUntilChanged().collect { (ready, _) -> if (ready) { aiStore.wake(AiJob.SORT, System.currentTimeMillis()); scheduler.startWorker() } } }
        StartupWork(
            work,
            seedFolders = folders::seedDefaults,
            sweepEmptyFolders = { folders.cleanupEmptyAutoFolders() },
            resumeQueue = { if (pending.observeCount().first() > 0) scheduler.startWorker() },
            resolveMissingCreators = { creatorResolver.resolveMissing() },
            refreshCreators = { creatorResolver.refreshSoon() },
            refreshShopRanges = {
                shopRanges.refreshSoon(links.observeAll().first().filter { it.category == LinkCategory.PRODUCT }.map { it.domain }.distinct())
            },
            tidyShareFiles = {
                inbox.deleteLeftovers()
                planner.deleteOldFiles()
            },
        ).run()
    }

    /** After an erase of everything that Android did not end itself. A link shared meanwhile first goes into the new, empty database. */
    private fun endApp() {
        scope.launch {
            database.release()
            withTimeoutOrNull(3_000) { waitingPipeline.idle() }
            closeApp()
        }
    }
}
