package com.stashista.core.domain

import com.stashista.core.domain.net.LocalSites
import com.stashista.core.model.AppSettings
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.fake.FakeAiStore
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakePendingRepository
import com.stashista.core.model.fake.FakeSettingsRepository
import java.util.concurrent.atomic.AtomicLong

class RecordingScheduler : SaveScheduler {
    var starts = 0
    val retries = mutableListOf<Long>()
    var cancelled = 0
    override fun startWorker() { starts++ }
    override fun scheduleRetry(delayMillis: Long) { retries += delayMillis }
    override fun cancelRetry() { cancelled++ }
}

/** Passes everything to [inner]; [afterFind] runs right after a row was looked up by key, to play "the user edited meanwhile". */
class HookedLinks(val inner: FakeLinkRepository, var afterFind: suspend (LinkItem?) -> Unit = {}) : LinkRepository by inner {
    override suspend fun findByKey(key: String): LinkItem? = inner.findByKey(key).also { afterFind(it) }
}

/** The pipeline over in-memory repositories and local servers. */
internal class SaveEnv(extraHosts: List<String> = emptyList(), settings: AppSettings = AppSettings(), ai: Boolean = false) {
    val sites = LocalSites(extraHosts)
    val clock = AtomicLong(1_000_000)
    val now: () -> Long = { clock.incrementAndGet() }
    val aiStore = FakeAiStore(now)
    val pending = FakePendingRepository(now)
    val repo = FakeLinkRepository(pending, aiStore, now)
    val links = HookedLinks(repo)
    val settings = FakeSettingsRepository(settings)
    val scheduler = RecordingScheduler()
    val monotonic = AtomicLong(0)
    val pipeline = DefaultSavePipeline(
        links, pending, Scraper(sites.client()), HostThrottle(0), this.settings, scheduler,
        aiReady = { ai }, now = now, clock = { monotonic.get() },
    )
    val worker = PendingWorker(pipeline, scheduler)

    fun close() = sites.close()
}
