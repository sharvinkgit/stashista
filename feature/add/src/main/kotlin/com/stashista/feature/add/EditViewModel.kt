package com.stashista.feature.add

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkEdit
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Outcome
import com.stashista.core.model.shelf.TagNames
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Serializable

internal data class EditForm(
    val id: Long,
    val entry: Entry,
    val tags: Tags,
    val error: Failure? = null,
    val saved: Boolean = false,
) : Serializable

internal class EditViewModel(
    private val services: AppServices,
    private val handle: SavedStateHandle,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val formState = mutableStateOf(handle.get<EditForm>(KEY))
    var form: EditForm?
        get() = formState.value
        private set(value) {
            formState.value = value
            handle[KEY] = value
        }

    /** The row is not there (any more). */
    var gone by mutableStateOf(false)
        private set
    private var saving = false

    fun open(id: Long) {
        if (form?.id == id) return
        form = null
        gone = false
        viewModelScope.launch {
            val row = quietly { services.links.get(id) }
            if (row == null) {
                gone = true
                return@launch
            }
            val own = TagNames.of(row)
            val entry = Entry.of(row)
            val library = quietly { services.links.observeAll().first() }.orEmpty()
            val offered = withContext(worker) { suggestTags(entry.shelf, "${entry.name} ${entry.detail}", library) }
            form = EditForm(id, entry, Tags(chosen = own, suggested = offered.suggested, common = offered.common, own = own, touched = true))
        }
    }

    fun edit(field: Field, value: String) = change { it.copy(entry = it.entry.typed(field, value), error = null) }
    fun toggleTag(tag: String) = change { it.copy(tags = it.tags.toggle(tag)) }
    fun addTag(typed: String) = change { it.copy(tags = it.tags.add(typed)) }

    private fun change(with: (EditForm) -> EditForm) {
        form = form?.let(with)
    }

    fun save() {
        val now = form ?: return
        if (saving) return
        saving = true
        viewModelScope.launch {
            val result = quietly {
                // Read again: a page read may have changed the row while the sheet was open. Untouched fields keep the new value.
                val row: LinkItem = services.links.get(now.id) ?: return@quietly Outcome.Failed(Failure.NOT_FOUND)
                val entry = now.entry
                fun value(field: Field, old: String?) = if (field in entry.touched) entry.own(field) else old
                services.links.edit(
                    now.id,
                    LinkEdit(
                        title = value(Field.NAME, row.title).orEmpty(),
                        detail = value(Field.DETAIL, row.detail).orEmpty(),
                        creatorName = value(Field.CREATOR, row.creatorName),
                        price = if (Field.PRICE in entry.touched) entry.own(Field.PRICE)?.let(::priceText) else row.price,
                        brand = value(Field.BRAND, row.brand),
                        tags = now.tags.chosen.toSet(),
                    ),
                )
            }
            saving = false
            change {
                if (result is Outcome.Ok) it.copy(saved = true)
                else it.copy(error = (result as? Outcome.Failed)?.reason ?: Failure.STORAGE)
            }
        }
    }

    fun close() {
        form = null
        gone = false
    }

    private companion object {
        const val KEY = "edit"
    }
}
