package com.stashista.core.domain

import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.PendingRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * "Is this link already here?" (PARITY B01, B08, B09; PLAN FIX-02, FIX-10, FIX-11). The database decides. A small
 * key-to-ID map only saves a lookup, and every hit in it is confirmed with one read by ID, so a deleted link can never
 * be reported as saved. Nothing blocks a thread: all calls suspend. Ported from v1.2 `DuplicateGuard`; its memory sets and
 * the 250 ms cold-start wait are gone.
 */
class DuplicateGuard(private val links: LinkRepository, private val pending: PendingRepository) {

    sealed interface Verdict {
        data class Saved(val linkId: Long, val title: String) : Verdict
        data object Waiting : Verdict
        data object New : Verdict
    }

    private val known = ConcurrentHashMap<String, Long>()

    /** Optional: loads every key at once. Without it the map fills as links are checked and saved. */
    suspend fun warmUp() {
        known.putAll(links.keys())
    }

    /** Forgets the key of every deleted link, as announced by the repository after the commit (PARITY B09). */
    fun track(scope: CoroutineScope): Job = scope.launch {
        links.deletedKeys.collect { gone -> known.keys.removeAll(gone) }
    }

    fun remember(key: String, linkId: Long) {
        if (key.isNotEmpty()) known[key] = linkId
    }

    /** Checks the memory map, then the database (key, then address), then the waiting queue. [key] must not be blank. */
    suspend fun check(url: String, key: String): Verdict {
        known[key]?.let { id ->
            val row = links.get(id)
            if (row != null && row.canonicalKey == key) return Verdict.Saved(row.id, row.title)
            known.remove(key, id)
        }
        val row = links.findByKey(key) ?: links.findByUrl(url)
        if (row != null) {
            known[row.canonicalKey] = row.id
            return Verdict.Saved(row.id, row.title)
        }
        return if (isWaiting(key)) Verdict.Waiting else Verdict.New
    }

    suspend fun isWaiting(key: String): Boolean =
        pending.observeAll().first().any { CanonicalKeys.keyOf(it.url) == key }
}
