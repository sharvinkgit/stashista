package com.stashista.core.share

import android.content.Context
import android.net.Uri
import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkKind
import com.stashista.core.model.LinkPrivacyScanner
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.Outcome
import com.stashista.core.model.PendingRepository
import com.stashista.core.model.PlainError
import com.stashista.core.model.PlainExport
import com.stashista.core.model.PlainFormat
import com.stashista.core.model.PlainImport
import com.stashista.core.model.PlainLinks
import com.stashista.core.model.PrivacyWarning
import com.stashista.core.model.SafeLog
import com.stashista.core.model.SaveExtras
import com.stashista.core.model.SavePipeline
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.SaveSource
import com.stashista.core.model.TextSafety
import com.stashista.core.model.UrlSafety
import com.stashista.core.model.UrlUtils
import com.stashista.core.model.shelf.TagNames
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Plain bookmarks and table files. [scope] outlives every screen; an erase cancels its jobs. A file from outside is read
 * only into memory, and only [add] writes, each link through [pipeline] like a shared one.
 */
class DefaultPlainLinks(
    context: Context,
    private val links: LinkRepository,
    private val pending: PendingRepository,
    private val pipeline: SavePipeline,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : PlainLinks {
    private val app = context.applicationContext

    override val state = MutableStateFlow<PlainImport>(PlainImport.Idle)

    private var reading: Job? = null

    @Volatile
    private var found: List<SaveRequest> = emptyList() // what the preview counted as new

    private class Library(val entries: List<PlainEntry>, val leftOut: Int)

    /** The web links, also those still waiting to be read. */
    private suspend fun library(): Library {
        val all = links.observeAll().first()
        val web = all.filter { (it.kind == LinkKind.LINK || it.kind == LinkKind.MAP) && (it.url.startsWith("http://") || it.url.startsWith("https://")) }
        val waiting = pending.observeAll().first().map { PlainEntry(it.url, it.title.orEmpty(), it.extras.tags) }
        return Library(web.map { PlainEntry(it.url, it.title, TagNames.of(it)) } + waiting, all.size - web.size)
    }

    override suspend fun exportPlan(): PlainExport = withContext(io) { // thousands of addresses: not on the main thread
        val library = library()
        val private = library.entries.filter { LinkPrivacyScanner.scan(it.address) == PrivacyWarning.SECRET_IN_URL }
        PlainExport(
            library.entries.size, library.leftOut,
            private.map { it.name.ifBlank { UrlUtils.domainOf(it.address) } },
        )
    }

    // In [scope], so that leaving the page does not leave half a file.
    override suspend fun export(target: String, format: PlainFormat): Outcome<Int> = scope.async(io) {
        try {
            val uri = Uri.parse(target)
            require(app.isFromAnotherApp(uri))
            val entries = library().entries
            checkNotNull(app.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use {
                if (format == PlainFormat.HTML) PlainFormats.writeHtml(entries, it) else PlainFormats.writeCsv(entries, it)
            }
            Outcome.Ok(entries.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) { // the disk, or whatever the app behind the address throws
            SafeLog.w("plain", "export failed")
            Outcome.Failed(Failure.STORAGE)
        }
    }.await()

    override fun read(source: String) {
        if (state.value is PlainImport.Adding || state.value == PlainImport.Reading) return
        state.value = PlainImport.Reading
        reading = scope.launch(io) {
            state.value = try {
                preview(source)
            } catch (e: CancellationException) {
                state.compareAndSet(PlainImport.Reading, PlainImport.Idle)
                throw e
            } catch (e: PlainReadException) {
                PlainImport.Failed(e.error)
            } catch (e: Exception) {
                SafeLog.w("plain", "read failed")
                PlainImport.Failed(PlainError.STORAGE)
            }
        }
    }

    private suspend fun preview(source: String): PlainImport {
        val uri = Uri.parse(source)
        require(app.isFromAnotherApp(uri))
        val bytes = checkNotNull(app.contentResolver.openInputStream(uri)).use(::readLimited)
        val entries = PlainFormats.read(bytes)
        if (entries.isEmpty()) return PlainImport.Failed(PlainError.NOTHING_FOUND)

        val saved = HashSet(links.keys().keys)
        pending.observeAll().first().forEach { saved += CanonicalKeys.keyOf(it.url) }
        val new = LinkedHashMap<String, SaveRequest>() // by key; a link listed twice gets the tags of both places
        var already = 0
        var refused = 0
        for (entry in entries) {
            val url = address(entry.address)
            val key = url?.let(CanonicalKeys::keyOf).orEmpty()
            if (url == null || key.isEmpty()) {
                refused++
                continue
            }
            if (key in saved) {
                already++
                continue
            }
            val tags = entry.tags.map { TextSafety.clean(it, FolderNormalizer.MAX_SEGMENT_LENGTH) }.filter { it.isNotEmpty() }
                .takeLast(MAX_TAGS) // the nearest folders
            val before = new[key]
            if (before != null) {
                already++
                new[key] = before.copy(extras = before.extras + SaveExtras(tags))
                continue
            }
            val name = TextSafety.clean(entry.name, MAX_NAME).takeIf { it.isNotEmpty() && it != entry.address }
            new[key] = SaveRequest(url, SaveSource.RECEIVED_LINK, title = name, extras = SaveExtras(tags))
        }
        currentCoroutineContext().ensureActive() // the page was left: keep nothing
        found = new.values.toList()
        return PlainImport.Preview(found.size, already, refused)
    }

    /** Null = not a web address: `javascript:`, `file:` and the like end here. */
    private fun address(text: String): String? {
        val t = text.trim()
        if (t.length > UrlSafety.MAX_LENGTH) return null
        if (!t.startsWith("http://", true) && !t.startsWith("https://", true) && !t.startsWith("www.", true)) return null
        return UrlUtils.normalizeUrl(t)?.let { UrlSafety.parse(it)?.url }
    }

    private fun readLimited(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return out.toByteArray()
            out.write(buffer, 0, n)
            if (out.size() > PlainFormats.MAX_BYTES) throw PlainReadException(PlainError.TOO_LARGE) // counted, not trusted
        }
    }

    override fun add() {
        val preview = state.value as? PlainImport.Preview ?: return
        val todo = found
        if (!state.compareAndSet(preview, PlainImport.Adding(0, todo.size))) return // a second tap
        scope.launch(io) {
            var added = 0
            var already = 0
            var failed = 0
            try {
                todo.forEachIndexed { index, request ->
                    when (pipeline.submit(request)) {
                        SaveResult.Queued -> added++
                        is SaveResult.AlreadySaved, SaveResult.AlreadyWaiting -> already++
                        else -> failed++
                    }
                    state.value = PlainImport.Adding(index + 1, todo.size)
                }
                state.value = PlainImport.Done(added, already, failed)
            } catch (e: CancellationException) {
                state.value = PlainImport.Idle
                throw e
            } catch (e: Exception) {
                SafeLog.w("plain", "import stopped")
                state.value = PlainImport.Failed(PlainError.STORAGE)
            }
        }
    }

    override fun clear() {
        if (state.value is PlainImport.Adding) return
        reading?.cancel()
        found = emptyList()
        state.value = PlainImport.Idle
    }

    private companion object {
        const val MAX_TAGS = 10
        const val MAX_NAME = 200
    }
}
