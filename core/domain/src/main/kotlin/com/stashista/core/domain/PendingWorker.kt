package com.stashista.core.domain

/**
 * What the pipeline needs from the system to run the queue later. The app implements it with WorkManager:
 * `save-queue` (network needed, one at a time, APPEND_OR_REPLACE) and `save-retry` (a second unique work).
 */
interface SaveScheduler {
    /** Runs [PendingWorker.run] soon. Called after a link was queued and on Sync. */
    fun startWorker()

    /** Runs the worker again after [delayMillis], with a network. Replaces an earlier retry. */
    fun scheduleRetry(delayMillis: Long)

    fun cancelRetry()
}

/** The save-retry schedule (PLAN section 4.3): 1 minute, 10 minutes, 1 hour, then every 6 hours. */
object SaveRetry {
    private const val MINUTE = 60_000L
    private val STEPS = longArrayOf(MINUTE, 10 * MINUTE, 60 * MINUTE)
    const val LATER: Long = 6 * 60 * MINUTE

    /** The wait after a run in which the most-tried waiting row has failed [attempts] times. */
    fun delayAfter(attempts: Int): Long = STEPS.getOrNull(attempts - 1) ?: if (attempts <= 0) MINUTE else LATER
}

/**
 * The background job (PARITY A17, FIX-20). It tries every waiting row once and always ends as finished, so new links
 * never wait behind an old failure. Rows left over start the retry schedule; failed rows are never deleted.
 */
class PendingWorker(private val pipeline: DefaultSavePipeline, private val scheduler: SaveScheduler) {
    suspend fun run() {
        val run = pipeline.runQueue() ?: return // another run is going and picks up new rows itself
        if (run.waiting > 0) scheduler.scheduleRetry(SaveRetry.delayAfter(run.mostAttempts)) else scheduler.cancelRetry()
    }
}
