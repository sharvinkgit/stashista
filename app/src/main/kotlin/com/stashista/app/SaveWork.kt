package com.stashista.app

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.stashista.core.domain.SaveScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

private const val QUEUE = "save-queue"
private const val RETRY = "save-retry"

/** Runs the waiting links once; the pipeline itself decides how long to wait before the next try. */
class SaveWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as StashistaApplication
        if (!app.newerData) app.container.pendingWorker.run() // the next start of the updated app resumes the queue
        return Result.success() // a failed row stays in the queue; the retry schedule is the pipeline's
    }
}

/** [SaveScheduler] over WorkManager (PLAN 4.3). Calls leave the caller's thread at once: WorkManager may touch the disk. */
class WorkSaveScheduler(private val context: Context, private val scope: CoroutineScope) : SaveScheduler {
    private val needsNetwork = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    private fun request(delayMillis: Long = 0) = OneTimeWorkRequestBuilder<SaveWorker>()
        .setConstraints(needsNetwork)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
        .apply { if (delayMillis > 0) setInitialDelay(delayMillis, TimeUnit.MILLISECONDS) }
        .build()

    override fun startWorker() = io { enqueueUniqueWork(QUEUE, ExistingWorkPolicy.APPEND_OR_REPLACE, request()) }

    override fun scheduleRetry(delayMillis: Long) = io { enqueueUniqueWork(RETRY, ExistingWorkPolicy.REPLACE, request(delayMillis)) }

    override fun cancelRetry() = io { cancelUniqueWork(RETRY) }

    private fun io(block: WorkManager.() -> Unit) {
        scope.launch(Dispatchers.IO) { WorkManager.getInstance(context).block() }
    }
}
