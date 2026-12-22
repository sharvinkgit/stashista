package com.stashista.feature.add

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.Failure
import com.stashista.core.model.ItemAddress
import com.stashista.core.model.ItemDraft
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkEdit
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.Outcome
import com.stashista.core.model.SaveExtras
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.SaveSource
import com.stashista.core.model.UrlUtils
import com.stashista.core.model.shelf.Detected
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.Shelves
import com.stashista.core.model.shelf.SmartInput
import com.stashista.core.model.shelf.TagNames
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A pause in typing before a page is read, so half an address is never fetched. */
internal const val PEEK_AFTER_MS = 600L

/** A passing message inside the sheet. */
internal enum class Note { NOT_SAVED, UNDO_FAILED }

internal class AddViewModel(
    private val services: AppServices,
    private val saved: SavedStateHandle,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val formState = mutableStateOf(saved.get<AddForm>(KEY) ?: AddForm())
    var form: AddForm
        get() = formState.value
        private set(value) {
            formState.value = value
            saved[KEY] = value
        }

    var peeking by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set
    var reading by mutableStateOf(false)
        private set
    var note by mutableStateOf<Note?>(null)

    /** The library row of what was just saved, once it is there, and how many its shelf has then. */
    var landed by mutableStateOf<Pair<LinkItem, Int>?>(null)
        private set

    private var detecting: Job? = null
    private var looking: Job? = null
    private var watching: Job? = null
    private var stale = false // closed before the typed text was read

    /** The sheet was opened, maybe with [text]. Also called again after a rotation or a restart. */
    fun open(text: String?) {
        if (stale) {
            stale = false
            detect(form.text)
        }
        if (text != null && text.take(MAX_PASTE) != form.openedWith) {
            form = AddForm(openedWith = text.take(MAX_PASTE))
            type(text)
        } else if (form.step == Step.Saved) {
            watch()
        } else if (!reading && looking?.isActive != true && form.items.size == 1 && !form.manual) {
            look(tagsOnly = false)
        }
    }

    /** The paste box. */
    fun type(text: String) {
        var input = text
        // A cut must not leave half a link behind.
        if (input.length > MAX_PASTE) {
            input = input.take(MAX_PASTE)
            input = input.dropLastWhile { !it.isWhitespace() }.ifEmpty { input }
        }
        if (input == form.text) return
        cancelWork()
        form = form.copy(text = input, done = null, error = null, hint = form.hint.takeIf { input.isEmpty() })
        detect(input)
    }

    private fun detect(input: String) {
        detecting = viewModelScope.launch {
            reading = true
            val found = withContext(worker) { SmartInput.detect(input) }
            apply(found)
            reading = false
        }
    }

    private fun apply(found: List<Detected>) {
        val old = form.items
        val items = found.mapNotNull {
            val entry = when (it) {
                is Detected.Link -> Entry.of(it)
                is Detected.Item -> Entry.of(it)
                is Detected.Unknown -> return@mapNotNull null
            }
            // More words around the same link or number keep what was typed for it.
            old.firstOrNull { o ->
                if (entry.url != null) o.url == entry.url else o.url == null && o.kind == entry.kind && o.detail == entry.detail
            } ?: entry
        }
        val same = items.map { it.url to it.detail } == old.map { it.url to it.detail }
        form = form.copy(
            items = items,
            unknown = found.firstOrNull() is Detected.Unknown,
            manual = false,
            choosingType = false,
            tags = if (same) form.tags else Tags(),
        )
        look(tagsOnly = false)
    }

    /** Tags, the duplicate check, then one look at the page. Everything here stops when the text changes or the sheet closes. */
    private fun look(tagsOnly: Boolean) {
        looking?.cancel()
        peeking = false
        if (form.items.isEmpty()) return
        looking = viewModelScope.launch {
            val library = library()
            offerTags(library)
            if (tagsOnly || form.items.size != 1) return@launch
            val entry = form.items[0]
            val existing = existing(entry)
            if (existing != null) {
                update { it.with(existing) }
                offerTags(library)
                return@launch
            }
            update { it.copy(duplicate = null) }
            val url = entry.url ?: return@launch
            if (entry.kind != LinkKind.LINK && !(entry.kind == LinkKind.MAP && url.startsWith("https:"))) return@launch
            delay(PEEK_AFTER_MS)
            peeking = true
            val result = quietly { services.pipeline.peek(url) }
            peeking = false
            if (result is Outcome.Ok && form.items.singleOrNull()?.url == url) {
                update { it.with(result.value) }
                offerTags(library)
            }
        }
    }

    private suspend fun library(): List<LinkItem> =
        services.links.observeAll().catch { emit(emptyList()) }.first()

    private suspend fun offerTags(library: List<LinkItem>) {
        val items = form.items
        if (items.isEmpty()) return
        val found = withContext(worker) {
            val each = items.map { suggestTags(it.shelf, "${it.name} ${it.detail}", library) }
            val suggested = each.flatMap { it.suggested }.distinctBy { it.lowercase() }.take(5)
            TagSuggestions(suggested, each.first().common.filter { tag -> suggested.none { it.equals(tag, ignoreCase = true) } })
        }
        form = form.copy(tags = form.tags.offered(found))
    }

    private suspend fun existing(entry: Entry): LinkItem? = quietly {
        if (entry.url != null) {
            val url = matchKey(entry.url) ?: return@quietly null
            services.links.findByKey(CanonicalKeys.keyOf(url)) ?: services.links.findByUrl(url)
        } else {
            ItemAddress.of(entry.kind, entry.detail)?.let { services.links.findByKey(it.key) }
        }
    }

    private fun update(change: (Entry) -> Entry) {
        val entry = form.items.singleOrNull() ?: return
        form = form.copy(items = listOf(change(entry)))
    }

    fun edit(field: Field, value: String) {
        update {
            val typed = it.typed(field, value)
            if (field == Field.DETAIL) typed.copy(duplicate = null) else typed
        }
        form = form.copy(error = null)
    }

    fun leaveOut(index: Int) {
        form = form.copy(items = form.items.filterIndexed { i, _ -> i != index })
        look(tagsOnly = false)
    }

    fun toggleTag(tag: String) {
        form = form.copy(tags = form.tags.toggle(tag))
    }

    fun addTag(typed: String) {
        form = form.copy(tags = form.tags.add(typed))
    }

    fun changeType() {
        form = form.copy(choosingType = !form.choosingType)
    }

    /** A type button: on the empty sheet, under "What is this?" or under "Change". Files come through [file]. */
    fun chooseType(type: Type) {
        val link = form.items.singleOrNull()?.takeIf { it.url != null }
        if (link != null) {
            val category = when (type) {
                Type.VIDEO -> LinkCategory.SOCIAL
                Type.PRODUCT -> LinkCategory.PRODUCT
                Type.WEBSITE -> LinkCategory.WEBSITE
                else -> return
            }
            val shelf = when (type) {
                Type.VIDEO -> Shelf.VIDEOS
                Type.PRODUCT -> Shelf.SHOPPING
                else -> Shelf.OTHERS
            }
            form = form.copy(items = listOf(link.copy(category = category, shelf = shelf)), choosingType = false)
            look(tagsOnly = true)
            return
        }
        val kind = when (type) {
            Type.MAP -> LinkKind.MAP
            Type.PHONE -> LinkKind.PHONE
            Type.EMAIL -> LinkKind.EMAIL
            Type.VIDEO, Type.PRODUCT, Type.WEBSITE -> {
                cancelWork()
                form = AddForm(hint = Hint.valueOf(type.name), openedWith = form.openedWith)
                return
            }
            Type.FILE -> return
        }
        cancelWork()
        val old = form.items.singleOrNull()
        val entry = old?.copy(kind = kind, duplicate = null, fileSource = null)
            ?: Entry(kind, Shelf.OTHERS).let {
                if (form.unknown) it.typed(Field.NAME, form.text.trim()) else it
            }
        form = form.copy(items = listOf(entry), unknown = false, manual = old == null || form.manual, choosingType = false, error = null)
        look(tagsOnly = false)
    }

    /** A file from the system picker. Only content:// addresses are taken. */
    fun file(source: String, name: String) {
        if (!source.startsWith("content://")) return
        cancelWork()
        val entry = Entry(LinkKind.FILE, Shelf.OTHERS, name = name.take(Field.NAME.max), fileSource = source)
        form = AddForm(items = listOf(entry), manual = true, openedWith = form.openedWith)
        look(tagsOnly = false)
    }

    fun save() {
        val items = form.items
        if (saving || reading || items.isEmpty()) return
        saving = true
        looking?.cancel()
        peeking = false
        form = form.copy(error = null, choosingType = false)
        viewModelScope.launch {
            try {
                val duplicate = items.singleOrNull()?.duplicate
                if (duplicate != null) saveAgain(items[0], duplicate) else saveNew(items)
            } finally {
                saving = false
            }
        }
    }

    /** One write on the row that is already there: typed fields and new tags. */
    private suspend fun saveAgain(entry: Entry, duplicate: Duplicate) {
        val row = quietly { services.links.get(duplicate.id) }
        if (row == null) {
            update { it.copy(duplicate = null) }
            saveNew(form.items)
            return
        }
        val tags = TagNames.of(row)
        val edit = LinkEdit(
            title = entry.own(Field.NAME) ?: row.title,
            detail = row.detail,
            creatorName = entry.own(Field.CREATOR) ?: row.creatorName,
            price = entry.own(Field.PRICE)?.let(::priceText) ?: row.price,
            brand = entry.own(Field.BRAND) ?: row.brand,
            tags = (tags + form.tags.chosen).distinctBy { it.lowercase() }.toSet(),
        )
        when (val result = quietly { services.links.edit(row.id, edit) }) {
            is Outcome.Ok -> finish(Done(now(), emptyList(), 1, 0, 0, edit.title, entry.shelf, entry.image), row.id)
            else -> form = form.copy(error = (result as? Outcome.Failed)?.reason ?: Failure.STORAGE)
        }
    }

    private suspend fun saveNew(items: List<Entry>) {
        val tags = form.tags.chosen
        val since = now() // taken before the save, so Undo knows what this save made
        val undo = mutableListOf<String>()
        var added = 0
        var already = 0
        var failure: Failure? = null
        var failed = 0
        var savedId: Long? = null
        for (entry in items) {
            val result = quietly { send(entry, tags) } ?: SaveResult.Failed(Failure.STORAGE)
            when (result) {
                SaveResult.Queued -> {
                    added++
                    undo += entry.url.orEmpty()
                }
                is SaveResult.Saved -> {
                    added++
                    savedId = result.linkId
                    quietly { services.links.get(result.linkId) }?.let { undo += it.url }
                }
                SaveResult.AlreadyWaiting -> added++ // an earlier save owns that row: no Undo for it
                is SaveResult.AlreadySaved -> {
                    already++
                    if (items.size == 1) {
                        update { it.copy(duplicate = Duplicate(result.linkId, result.title)) }
                        return
                    }
                }
                SaveResult.NotALink -> {
                    failed++
                    failure = Failure.INVALID_LINK
                }
                is SaveResult.Failed -> {
                    failed++
                    failure = result.reason
                }
            }
        }
        if (added == 0 && failed > 0) {
            form = form.copy(error = failure)
            return
        }
        val first = items[0]
        finish(Done(since, undo, added, already, failed, first.name.ifBlank { first.detail }, first.shelf, first.image), savedId)
    }

    private suspend fun send(entry: Entry, tags: List<String>): SaveResult {
        val url = entry.url
            ?: return services.pipeline.saveItem(ItemDraft(entry.kind, entry.name.trim(), entry.detail.trim(), tags, entry.fileSource))
        val extras = SaveExtras(
            tags = tags,
            creatorName = entry.own(Field.CREATOR),
            price = entry.own(Field.PRICE)?.let(::priceText),
            brand = entry.own(Field.BRAND),
            category = entry.category,
        )
        return services.pipeline.submit(SaveRequest(url, SaveSource.ADD_DIALOG, entry.own(Field.NAME), extras = extras))
    }

    private fun finish(done: Done, id: Long?) {
        cancelWork()
        form = AddForm(done = done, openedWith = form.openedWith)
        watch(id)
    }

    // shortcut: a short link is stored under another address, so its row is not found and "See it" stays away.
    private fun watch(id: Long? = null) {
        watching?.cancel()
        landed = null
        val done = form.done ?: return
        if (done.added != 1) return
        val address = done.undo.singleOrNull()
        val key = address?.let(::matchKey)?.let(CanonicalKeys::keyOf)
        watching = viewModelScope.launch {
            services.links.observeAll().catch { }.collect { all ->
                val row = all.firstOrNull { it.id == id || it.url == address || (!key.isNullOrEmpty() && it.canonicalKey == key) }
                landed = row?.let { found -> found to all.count { Shelves.of(it) == Shelves.of(found) } }
            }
        }
    }

    fun undo() {
        val done = form.done ?: return
        if (done.undo.isEmpty() || saving) return
        saving = true
        watching?.cancel()
        viewModelScope.launch {
            var all = true
            for (url in done.undo) all = quietly { services.pipeline.cancel(url, done.since) } == true && all
            saving = false
            note = if (all) Note.NOT_SAVED else Note.UNDO_FAILED
            another()
        }
    }

    fun another() {
        cancelWork()
        landed = null
        form = AddForm(openedWith = form.openedWith)
    }

    /** What was typed stays for the next time; a finished save does not. */
    fun close() {
        stale = reading
        cancelWork()
        note = null
        form = if (form.done != null) AddForm() else form.copy(openedWith = null, choosingType = false)
    }

    private fun cancelWork() {
        detecting?.cancel()
        looking?.cancel()
        watching?.cancel()
        reading = false
        peeking = false
    }

    private companion object {
        const val KEY = "add"
    }
}

/** Null when [block] threw. The reason is not logged: it could hold the pasted text. */
internal suspend fun <T> quietly(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
