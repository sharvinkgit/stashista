package com.stashista.app

import com.stashista.core.model.SafeLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What the app does after it starts (PLAN section 3; PARITY C10, G17, I04, D01). Nothing here reads a page before the
 * first screen: the quick database steps run at once, the network steps wait. No AI, and no re-check of categories: that
 * is a Settings tool now (FIX-10). Each step stands alone, so one failure never stops the others. A step's own work
 * runs in the app's scope, so [run] returns as soon as the delays are scheduled.
 */
class StartupWork(
    private val scope: CoroutineScope,
    private val seedFolders: suspend () -> Unit,
    private val sweepEmptyFolders: suspend () -> Unit,
    private val resumeQueue: suspend () -> Unit,
    private val resolveMissingCreators: suspend () -> Unit,
    private val refreshCreators: () -> Unit,
    private val refreshShopRanges: suspend () -> Unit,
    private val tidyShareFiles: suspend () -> Unit = {},
) {
    fun run() {
        scope.launch {
            step("seed") { seedFolders() }
            step("sweep") { sweepEmptyFolders() }
            step("queue") { resumeQueue() }
            step("share files") { tidyShareFiles() }
        }
        scope.launch {
            delay(CREATOR_DELAY_MS)
            step("creators") { resolveMissingCreators() }
            step("profiles") { refreshCreators() }
        }
        scope.launch {
            delay(SHOP_DELAY_MS)
            step("shops") { refreshShopRanges() }
        }
    }

    private suspend fun step(name: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLog.w("startup", "step $name failed") // the next start tries again
        }
    }

    companion object {
        const val CREATOR_DELAY_MS = 8_000L
        const val SHOP_DELAY_MS = 20_000L
    }
}
