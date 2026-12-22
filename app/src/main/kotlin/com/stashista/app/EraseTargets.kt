package com.stashista.app

import android.content.Context
import androidx.work.WorkManager
import androidx.work.await
import coil3.ImageLoader
import com.stashista.core.data.WritesRefusedException
import com.stashista.core.model.SavePipeline
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.ShredPart
import com.stashista.core.model.ShredTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import java.util.concurrent.ConcurrentLinkedQueue

/** Downloaded pictures, on disk and in memory. */
class PictureShredTarget(private val loader: () -> ImageLoader) : ShredTarget {
    override val parts = setOf(ShredPart.IMAGE_CACHE, ShredPart.LINKS)
    override suspend fun stop() = Unit
    override suspend fun erase(parts: Set<ShredPart>) {
        val loader = loader()
        loader.memoryCache?.clear()
        loader.diskCache?.let {
            it.clear()
            check(it.size == 0L) { "pictures left" }
        }
    }
    override suspend fun resume() = Unit
}

/** The save queue and every job in [work]. It owns no data; [parts] is what its jobs write, reported when they do not stop. */
class WorkShredTarget(private val context: Context, private val work: CoroutineScope, private val start: () -> Unit) : ShredTarget {
    override val parts = setOf(ShredPart.LINKS, ShredPart.PROFILES)
    override suspend fun stop() {
        WorkManager.getInstance(context).cancelAllWork().await()
        work.coroutineContext.job.children.toList().onEach { it.cancel() }.joinAll()
    }
    override suspend fun erase(parts: Set<ShredPart>) = Unit
    override suspend fun resume() = start()
}

/** A link that is shared while things are erased waits for the end: it is neither lost nor erased with the rest. */
class WaitingPipeline(private val real: SavePipeline) : SavePipeline by real {
    private val submitting = MutableStateFlow(0)
    private val arrived = ConcurrentLinkedQueue<SaveRequest>()
    @Volatile private var started = false

    override suspend fun submit(request: SaveRequest): SaveResult {
        if (!started) arrived += request
        submitting.update { it + 1 }
        try {
            while (true) {
                try {
                    return real.submit(request)
                } catch (e: WritesRefusedException) {
                    delay(100)
                }
            }
        } finally {
            submitting.update { it - 1 }
        }
    }

    /** The start is over. [again]: "Try again" may have erased what arrived meanwhile, so it is saved once more. */
    suspend fun started(again: Boolean) {
        started = true
        if (again) arrived.forEach { submit(it) }
        arrived.clear()
    }

    /** Returns when no link is on its way into the queue. */
    suspend fun idle() {
        submitting.first { it == 0 }
    }
}
