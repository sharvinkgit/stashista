package com.stashista.app

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.stashista.core.ui.TITLE_CUT
import com.stashista.core.model.SafeLog
import com.stashista.core.model.SavePipeline
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.ui.shell.ToastMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.stashista.core.ui.R as UiR
import com.stashista.feature.add.R as AddR

/** More than [limit] calls within [windowMs] are too many (PARITY C11). Counts only; the caller decides what that means. */
class FloodGate(private val limit: Int = 20, private val windowMs: Long = 10_000, private val now: () -> Long = SystemClock::elapsedRealtime) {
    private val times = ArrayDeque<Long>()

    /** False = one too many. It counts as well, so a steady flood stays too many. */
    @Synchronized
    fun admit(): Boolean {
        val at = now()
        while (times.isNotEmpty() && at - times.first() >= windowMs) times.removeFirst()
        times.addLast(at)
        if (times.size > limit + 1) times.removeFirst()
        return times.size <= limit
    }

    @Synchronized
    fun reset() = times.clear()
}

/**
 * What other apps sent and what still waits for the screen or for an answer. One for the whole app, so turning the phone or closing the
 * share card loses nothing.
 */
class IncomingBox(
    private val context: Context,
    private val scope: CoroutineScope,
    private val pipeline: SavePipeline,
    private val links: FloodGate = FloodGate(),
    /** Files have no waiting queue and take room, so fewer are let in and the rest are refused. */
    val files: FloodGate = FloodGate(limit = 5),
) {
    /** A preview page (a route of `:feature:profiles`) to open as soon as the tabs are there. */
    var page by mutableStateOf<Any?>(null)
    var toast by mutableStateOf<ToastMessage?>(null)

    /** Links over the limit. They are in the waiting queue already; "Do not keep" takes them out again. 0 = no question. */
    var extras by mutableIntStateOf(0)
        private set
    private val over = ArrayList<Pair<String, Long>>()

    /** Queues one link from outside. [since] is a time before this call, for Undo. */
    suspend fun submit(link: Incoming.SaveUrl, since: Long): SaveResult {
        val fits = links.admit() && extras == 0 // while the question is open, more links join it
        val result = pipeline.submit(SaveRequest(link.url, link.source, link.title))
        if (!fits && result == SaveResult.Queued) {
            synchronized(over) {
                over += link.url to since
                extras = over.size
            }
        }
        return result
    }

    fun answer(keep: Boolean) {
        val asked = synchronized(over) {
            over.toList().also {
                over.clear()
                extras = 0
            }
        }
        links.reset()
        if (!keep) scope.launch { asked.forEach { (url, since) -> cancel(url, since) } }
    }

    /** "Open with": saved at once, with Undo (PARITY C12). */
    fun openWith(link: Incoming.SaveUrl) {
        scope.launch {
            val since = System.currentTimeMillis()
            val result = try {
                submit(link, since)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SafeLog.w("incoming", "save failed") // the reason could hold the link
                null
            }
            toast = when (result) {
                SaveResult.Queued, is SaveResult.Saved ->
                    ToastMessage(context.getString(R.string.incoming_saving), context.getString(UiR.string.menu_undo)) { undo(link.url, since) }
                is SaveResult.AlreadySaved -> ToastMessage(context.getString(R.string.incoming_already_saved, result.title.take(TITLE_CUT)))
                SaveResult.AlreadyWaiting -> ToastMessage(context.getString(R.string.incoming_already_waiting))
                SaveResult.NotALink -> ToastMessage(context.getString(R.string.incoming_no_link))
                is SaveResult.Failed, null -> ToastMessage(context.getString(R.string.incoming_failed))
            }
        }
    }

    private fun undo(url: String, since: Long) {
        scope.launch {
            toast = ToastMessage(context.getString(if (cancel(url, since)) AddR.string.add_not_saved else AddR.string.add_undo_failed))
        }
    }

    private suspend fun cancel(url: String, since: Long): Boolean = try {
        pipeline.cancel(url, since)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        SafeLog.w("incoming", "undo failed")
        false
    }
}
