package com.stashista.feature.settings

import com.stashista.core.model.FieldType
import com.stashista.core.model.Folder
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.PersonalField

/** The numbers on the stats card (v1.2 VaultStats, PARITY L01). */
internal data class LibraryStats(
    val links: Int = 0,
    val products: Int = 0,
    val websites: Int = 0,
    val social: Int = 0,
    val pending: Int = 0,
    val inCart: Int = 0,
    val orders: Int = 0,
    val folders: Int = 0,
    val missingPrices: Int = 0,
)

internal fun libraryStats(links: List<LinkItem>, folders: List<Folder>, pending: Int): LibraryStats {
    val products = links.filter { it.category == LinkCategory.PRODUCT && !it.isOrder }
    return LibraryStats(
        links = links.size,
        products = products.size,
        websites = links.count { it.category == LinkCategory.WEBSITE },
        social = links.count { it.category == LinkCategory.SOCIAL },
        pending = pending,
        inCart = links.count { it.inCart && !it.isOrder },
        orders = links.count { it.isOrder },
        folders = folders.size,
        missingPrices = products.count { it.price.isNullOrBlank() },
    )
}

// ---- Personal details (v1.2 PersonalDataScreen, PARITY L07) ----

/** The first common type not added yet, so adding fields is quick. */
internal fun suggestNextType(existing: List<PersonalField>): FieldType {
    val used = existing.map { it.type }.toSet()
    val order = listOf(
        FieldType.NAME, FieldType.EMAIL, FieldType.PHONE, FieldType.ADDRESS,
        FieldType.CITY, FieldType.STATE, FieldType.ZIP, FieldType.COUNTRY,
    )
    return order.firstOrNull { it !in used } ?: FieldType.TEXT
}

/** A label that is empty or still the old type's name follows the new type; anything the user wrote stays. */
internal fun labelAfterTypeChange(label: String, old: FieldType, new: FieldType): String =
    if (label.isBlank() || label.trim().equals(old.label, ignoreCase = true)) {
        if (new == FieldType.TEXT) "" else new.label
    } else {
        label
    }

internal fun isMultiline(type: FieldType) = type == FieldType.ADDRESS || type == FieldType.TEXT

internal enum class FieldProblem { LABEL_MISSING, VALUE_MISSING }

/** Empty when the field can be saved. */
internal fun problemsOf(label: String, value: String): Set<FieldProblem> = buildSet {
    if (label.isBlank()) add(FieldProblem.LABEL_MISSING)
    if (value.isBlank()) add(FieldProblem.VALUE_MISSING)
}

/** Trimmed; a single-line type loses its line breaks (v1.2). */
internal fun cleanField(field: PersonalField): PersonalField {
    val value = field.value.trim()
    return field.copy(
        label = field.label.trim(),
        value = if (isMultiline(field.type)) value else value.replace(Regex("\\s*\\n\\s*"), ", "),
    )
}

/** What a list row shows instead of the value. A fixed length, so the dots do not hint at the real one. */
internal const val MASK = "••••••••"
