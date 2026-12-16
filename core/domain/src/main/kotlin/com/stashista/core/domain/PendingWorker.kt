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
class PendingWorker(
    private val pipeline: DefaultSavePipeline,
    private val scheduler: SaveScheduler,
    /** Drains the AI queue after the save queue, in the same background run (PLAN 4.5). Null until the app wires AI. */
    private val aiQueue: AiQueueWorker? = null,
) {
    suspend fun run() {
        val run = pipeline.runQueue() ?: return // another run is going and picks up new rows itself
        val aiWait = try {
            aiQueue?.drain()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            SaveRetry.LATER // the AI step never stops the retry of the save rows
        }
        val saveWait = if (run.waiting > 0) SaveRetry.delayAfter(run.mostAttempts) else null
        val wait = listOfNotNull(saveWait, aiWait).minOrNull()
        if (wait != null) scheduler.scheduleRetry(wait) else scheduler.cancelRetry()
    }
}
