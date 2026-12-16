package com.stashista.core.model.fake

import com.stashista.core.model.AppSettings
import com.stashista.core.model.Failure
import com.stashista.core.model.HistoryEntry
import com.stashista.core.model.HistoryRepository
import com.stashista.core.model.Outcome
import com.stashista.core.model.PersonalDetails
import com.stashista.core.model.PersonalDetailsRepository
import com.stashista.core.model.PersonalField
import com.stashista.core.model.SettingsRepository
import com.stashista.core.model.SitePriceRange
import com.stashista.core.model.SitePriceRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Settings in memory. Pass `null` to test the moment before the first read. */
class FakeSettingsRepository(initial: AppSettings? = AppSettings()) : SettingsRepository {
    override val settings = MutableStateFlow(initial)

    override suspend fun update(change: (AppSettings) -> AppSettings) =
        settings.update { change(it ?: AppSettings()) }
}

/** Shop price ranges in memory. A failure makes a domain wait 1, 2, 4, then 7 days; a stored range clears it. */
class FakeSitePriceRepository : SitePriceRepository {
    private val ranges = MutableStateFlow<Map<String, SitePriceRange>>(emptyMap())
    private val failures = mutableMapOf<String, Pair<Int, Long>>()

    private fun key(domain: String) = domain.lowercase().removePrefix("www.")

    override fun observeAll(): Flow<Map<String, SitePriceRange>> = ranges

    override suspend fun put(range: SitePriceRange) {
        synchronized(failures) { failures.remove(key(range.domain)) }
        ranges.update { it + (key(range.domain) to range) }
    }

    override suspend fun isDue(domain: String, now: Long): Boolean = synchronized(failures) {
        val (count, at) = failures[key(domain)] ?: return true
        now >= at + WAIT_DAYS[minOf(count, WAIT_DAYS.size) - 1] * DAY
    }

    override suspend fun recordFailure(domain: String, now: Long) = synchronized(failures) {
        failures[key(domain)] = (failures[key(domain)]?.first ?: 0) + 1 to now
    }

    private val aiChecks = mutableMapOf<String, Long>()

    override suspend fun tryReserveAiCheck(domain: String, now: Long, dayStart: Long, dailyLimit: Int): Boolean =
        synchronized(aiChecks) {
            val last = aiChecks[key(domain)]
            when {
                last != null && now - last < AI_DAYS * DAY -> false
                aiChecks.values.count { it >= dayStart } >= dailyLimit -> false
                else -> {
                    aiChecks[key(domain)] = now
                    true
                }
            }
        }

    private companion object {
        val WAIT_DAYS = listOf(1L, 2L, 4L, 7L)
        const val AI_DAYS = 30L
        const val DAY = 24 * 60 * 60 * 1000L
    }
}

/** Browser history in memory, newest first. A repeat visit of the newest address only updates it. */
class FakeHistoryRepository(private val now: () -> Long = System::currentTimeMillis) : HistoryRepository {
    private var lastId = 0L
    private val rows = MutableStateFlow<List<HistoryEntry>>(emptyList())

    override fun observeRecent(limit: Int): Flow<List<HistoryEntry>> =
        rows.map { it.take(limit) }.distinctUntilChanged()

    override suspend fun record(url: String, title: String?) {
        if (url.isBlank() || url.startsWith("about:")) return
        synchronized(rows) {
            rows.update { list ->
                val first = list.firstOrNull()
                if (first?.url == url) {
                    listOf(first.copy(title = title ?: first.title, visitedAt = now())) + list.drop(1)
                } else {
                    listOf(HistoryEntry(++lastId, url, title.orEmpty(), now())) + list
                }
            }
        }
    }

    override suspend fun delete(id: Long) = rows.update { list -> list.filterNot { it.id == id } }
    override suspend fun clear() = rows.update { emptyList() }
}

/** Personal details in memory, in the order added. Set [unreadable] to show rows that could not be opened. */
class FakePersonalDetailsRepository(unreadable: Int = 0) : PersonalDetailsRepository {
    private var lastId = 0L
    private val details = MutableStateFlow(PersonalDetails(emptyList(), unreadable))

    override fun observe(): Flow<PersonalDetails> = details

    override suspend fun save(field: PersonalField): Outcome<Long> = synchronized(details) {
        val fields = details.value.fields
        if (field.id == 0L) {
            val row = field.copy(id = ++lastId)
            details.update { it.copy(fields = fields + row) }
            Outcome.Ok(row.id)
        } else if (fields.none { it.id == field.id }) {
            Outcome.Failed(Failure.NOT_FOUND)
        } else {
            details.update { it.copy(fields = fields.map { old -> if (old.id == field.id) field else old }) }
            Outcome.Ok(field.id)
        }
    }

    override suspend fun delete(id: Long) = details.update { d -> d.copy(fields = d.fields.filterNot { it.id == id }) }
}
