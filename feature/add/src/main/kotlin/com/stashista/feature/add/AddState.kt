package com.stashista.feature.add

import com.stashista.core.model.Failure
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.LinkPeek
import com.stashista.core.model.TextSafety
import com.stashista.core.model.UrlUtils
import com.stashista.core.model.shelf.Detected
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.Shelves
import java.io.Serializable

internal const val MAX_PASTE = 10_000
internal const val MAX_TAG = 20

internal enum class Field(val max: Int) { NAME(90), DETAIL(500), CREATOR(60), PRICE(20), BRAND(40) }

/** A saved row that has the same link, number or file. */
internal data class Duplicate(val id: Long, val title: String) : Serializable

/** One thing on the sheet. [url] is set for web links only. A field in [touched] was typed: nothing else may change it. */
internal data class Entry(
    val kind: LinkKind,
    val shelf: Shelf,
    val url: String? = null,
    val name: String = "",
    val detail: String = "",
    val creator: String = "",
    val price: String = "",
    val brand: String = "",
    val image: String? = null,
    val touched: Set<Field> = emptySet(),
    val category: LinkCategory? = null, // set by "Change"
    val fileSource: String? = null,
    val duplicate: Duplicate? = null,
) : Serializable {
    fun typed(field: Field, value: String): Entry {
        val text = value.take(field.max)
        val next = when (field) {
            Field.NAME -> copy(name = text)
            Field.DETAIL -> copy(detail = text)
            Field.CREATOR -> copy(creator = text)
            Field.PRICE -> copy(price = text)
            Field.BRAND -> copy(brand = text)
        }
        return next.copy(touched = touched + field)
    }

    /** [value] when the person typed it, else null: what was only guessed or read is read again by the pipeline. */
    fun own(field: Field): String? = when (field) {
        Field.NAME -> name
        Field.DETAIL -> detail
        Field.CREATOR -> creator
        Field.PRICE -> price
        Field.BRAND -> brand
    }.trim().takeIf { field in touched && it.isNotEmpty() }

    private fun filled(field: Field, old: String, found: String?): String =
        if (field in touched || found.isNullOrBlank()) old else TextSafety.clean(found, field.max)

    fun with(peek: LinkPeek): Entry = copy(
        name = filled(Field.NAME, name, peek.title),
        creator = filled(Field.CREATOR, creator, peek.creatorName),
        price = filled(Field.PRICE, price, peek.price),
        brand = filled(Field.BRAND, brand, peek.brand),
        image = peek.imageUrl ?: image,
    )

    fun with(saved: LinkItem): Entry = copy(
        name = filled(Field.NAME, name, saved.title),
        image = saved.imageUrl ?: image,
        duplicate = Duplicate(saved.id, saved.title),
    )

    companion object {
        fun of(found: Detected.Link) = Entry(found.kind, found.shelf, url = found.url, name = found.name)

        fun of(found: Detected.Item) = Entry(
            found.draft.kind, Shelf.OTHERS, name = found.draft.title, detail = found.draft.detail,
        )

        fun of(saved: LinkItem) = Entry(
            saved.kind, Shelves.of(saved) ?: Shelf.SHOPPING, name = saved.title, detail = saved.detail,
            creator = saved.creatorName.orEmpty(), price = saved.price.orEmpty(), brand = saved.brand.orEmpty(),
            image = saved.imageUrl,
        )
    }
}

internal fun matchKey(url: String): String? = UrlUtils.normalizeUrl(url)

/** "1,299" typed into "Price in ₹" is stored like every other price. */
internal fun priceText(typed: String): String =
    if (typed.all { it.isDigit() || it == ',' || it == '.' || it == ' ' }) "₹$typed" else typed

/** What was saved just now. [undo] holds the addresses of rows that this save made. */
internal data class Done(
    val since: Long,
    val undo: List<String>,
    val added: Int,
    val already: Int,
    val failed: Int,
    val name: String,
    val shelf: Shelf,
    val image: String? = null,
) : Serializable

/** Which field to paste or type next, after a type was chosen on an empty box. */
internal enum class Hint { VIDEO, PRODUCT, WEBSITE }

internal enum class Step { Empty, Recognised, Unknown, Several, Saved }

internal data class AddForm(
    val text: String = "",
    val items: List<Entry> = emptyList(),
    val unknown: Boolean = false,
    val manual: Boolean = false, // made from a type button: the paste box is hidden
    val hint: Hint? = null,
    val choosingType: Boolean = false,
    val tags: Tags = Tags(),
    val done: Done? = null,
    val error: Failure? = null,
    val openedWith: String? = null,
) : Serializable {
    val step: Step
        get() = when {
            done != null -> Step.Saved
            items.size > 1 -> Step.Several
            items.size == 1 -> Step.Recognised
            unknown -> Step.Unknown
            else -> Step.Empty
        }
}

/** Chips of the sheet. [touched] = the person chose: new suggestions no longer tick anything. */
internal data class Tags(
    val chosen: List<String> = emptyList(),
    val suggested: List<String> = emptyList(),
    val common: List<String> = emptyList(),
    val own: List<String> = emptyList(),
    val touched: Boolean = false,
) : Serializable {
    val all: List<String> get() = (own + suggested + common + chosen).distinctBy { it.lowercase() }

    fun toggle(tag: String) = copy(chosen = if (tag in chosen) chosen - tag else chosen + tag, touched = true)

    fun add(typed: String): Tags {
        val name = TextSafety.clean(typed.replace(',', ' '), MAX_TAG).replaceFirstChar { it.titlecase() }
        if (name.isEmpty()) return this
        val old = all.firstOrNull { it.equals(name, ignoreCase = true) }
        val tag = old ?: name
        return copy(chosen = if (tag in chosen) chosen else chosen + tag, own = if (old == null) listOf(tag) + own else own, touched = true)
    }

    fun offered(found: TagSuggestions) = copy(
        suggested = found.suggested,
        common = found.common,
        chosen = if (touched) chosen else found.suggested,
    )
}
