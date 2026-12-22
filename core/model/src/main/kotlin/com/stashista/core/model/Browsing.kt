package com.stashista.core.model

import kotlinx.coroutines.flow.Flow

interface HistoryRepository {
    fun observeRecent(limit: Int = 500): Flow<List<HistoryEntry>>
    suspend fun record(url: String, title: String?)
    suspend fun delete(id: Long)
    suspend fun clear()
}

data class HistoryEntry(
    val id: Long = 0,
    val url: String,
    val title: String,
    val visitedAt: Long = System.currentTimeMillis(),
)

/** Kind of a personal detail, used by the browser's Fill. (v1.2) */
enum class FieldType(val label: String) {
    NAME("Full name"),
    FIRST_NAME("First name"),
    LAST_NAME("Last name"),
    EMAIL("Email"),
    PHONE("Phone"),
    ADDRESS("Street address"),
    CITY("City"),
    STATE("State / Region"),
    ZIP("Postal code"),
    COUNTRY("Country"),
    COMPANY("Company"),
    TEXT("Free text");

    companion object {
        fun fromName(name: String?): FieldType = entries.firstOrNull { it.name == name } ?: TEXT
    }
}

data class PersonalField(val id: Long = 0, val label: String, val value: String, val type: FieldType)

data class PersonalDetails(
    val fields: List<PersonalField>,
    val unreadable: Int, // unreadable rows are kept, never deleted
)

interface PersonalDetailsRepository {
    fun observe(): Flow<PersonalDetails>
    suspend fun save(field: PersonalField): Outcome<Long>
    suspend fun delete(id: Long)
}

enum class OpenWith { AUTO, EXTERNAL_BROWSER }

interface LinkOpener { // refuses anything UrlSafety does not accept
    fun open(url: String, with: OpenWith = OpenWith.AUTO): Outcome<Unit>
    fun sharePlain(url: String, title: String?): Outcome<Unit>
    /** Page, map, dialler (never calls by itself), email or file, by [LinkItem.kind]. */
    fun openItem(link: LinkItem): Outcome<Unit> = TODO("T5-07")
}
