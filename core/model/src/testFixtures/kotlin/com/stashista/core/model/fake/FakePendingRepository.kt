package com.stashista.core.model.fake

import com.stashista.core.model.Failure
import com.stashista.core.model.PendingLink
import com.stashista.core.model.PendingRepository
import com.stashista.core.model.SaveExtras
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** The waiting queue in memory, oldest first. The same address is one row (PARITY A15). */
class FakePendingRepository(private val now: () -> Long = System::currentTimeMillis) : PendingRepository {
    private val lock = Any()
    private var lastId = 0L
    private val rows = MutableStateFlow<List<PendingLink>>(emptyList())

    override fun observeAll(): Flow<List<PendingLink>> = rows
    override fun observeCount(): Flow<Int> = rows.map { it.size }.distinctUntilChanged()
    override suspend fun next(excluding: Set<Long>) = rows.value.firstOrNull { it.id !in excluding }

    override suspend fun add(url: String, title: String?, folderPath: String?): Long = synchronized(lock) {
        val old = rows.value.find { it.url == url }
        if (old != null) {
            if (!title.isNullOrBlank()) edit(old.id) { it.copy(title = title) }
            old.id
        } else {
            val row = PendingLink(++lastId, url, title, folderPath, now(), attempts = 0, lastError = null)
            rows.update { it + row }
            row.id
        }
    }

    override suspend fun remove(id: Long) = rows.update { list -> list.filterNot { it.id == id } }

    override suspend fun markFailed(id: Long, error: Failure) =
        edit(id) { it.copy(attempts = it.attempts + 1, lastError = error) }

    override suspend fun addExtras(url: String, extras: SaveExtras): Boolean = synchronized(lock) {
        val row = rows.value.find { it.url == url } ?: return false
        edit(row.id) { it.copy(extras = it.extras + extras) }
        true
    }

    private fun edit(id: Long, change: (PendingLink) -> PendingLink) =
        rows.update { list -> list.map { if (it.id == id) change(it) else it } }
}
