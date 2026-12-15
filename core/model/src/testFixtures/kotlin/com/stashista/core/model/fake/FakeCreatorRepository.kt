package com.stashista.core.model.fake

import com.stashista.core.model.Creator
import com.stashista.core.model.CreatorMatch
import com.stashista.core.model.CreatorRepository
import com.stashista.core.model.CreatorSite
import com.stashista.core.model.LinkRepository
import com.stashista.core.model.MatchStrength
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Creators, same-person questions and sites in memory. Saved counts come from [links]. */
class FakeCreatorRepository(private val links: LinkRepository = FakeLinkRepository()) : CreatorRepository {
    private class Question(val strength: MatchStrength, val same: Boolean?)

    private val lock = Any()
    private var lastPerson = 0L
    private var lastSite = 0L
    private val creators = MutableStateFlow<Map<String, Creator>>(emptyMap())
    private val questions = MutableStateFlow<Map<Pair<String, String>, Question>>(emptyMap())
    private val sites = MutableStateFlow<List<CreatorSite>>(emptyList())

    private fun pair(a: String, b: String) = if (a < b) a to b else b to a

    override fun observeAll(): Flow<List<Creator>> = creators.map { it.values.toList() }.distinctUntilChanged()
    override fun observeSavedCounts(): Flow<Map<String, Int>> = links.observeAll()
        .map { list -> list.mapNotNull { it.creatorId }.groupingBy { it }.eachCount() }
        .distinctUntilChanged()
    override suspend fun get(id: String) = creators.value[id]

    override suspend fun upsert(creator: Creator) = creators.update { map ->
        val old = map[creator.id]
        map + (creator.id to if (old == null) creator else creator.copy(
            displayName = creator.displayName ?: old.displayName,
            avatarUrl = creator.avatarUrl ?: old.avatarUrl,
            followers = creator.followers ?: old.followers,
            bioLinks = creator.bioLinks.ifEmpty { old.bioLinks },
            personId = creator.personId ?: old.personId,
        ))
    }

    override suspend fun needingRefresh(olderThan: Long, limit: Int) =
        creators.value.values.filter { it.updatedAt < olderThan }.take(limit)

    override fun observeOpenMatches(): Flow<List<CreatorMatch>> = combine(creators, questions) { people, open ->
        open.filterValues { it.same == null }.mapNotNull { (ids, q) ->
            val a = people[ids.first] ?: return@mapNotNull null
            val b = people[ids.second] ?: return@mapNotNull null
            CreatorMatch(a, b, q.strength)
        }
    }.distinctUntilChanged()

    override suspend fun suggestMatch(a: String, b: String, strength: MatchStrength) = questions.update { map ->
        if (map[pair(a, b)]?.same != null) map else map + (pair(a, b) to Question(strength, null))
    }

    override suspend fun answerMatch(a: String, b: String, same: Boolean) {
        questions.update { it + (pair(a, b) to Question(it[pair(a, b)]?.strength ?: MatchStrength.NAME, same)) }
        if (same) join(a, b)
    }

    override suspend fun join(a: String, b: String) = synchronized(lock) {
        creators.update { map ->
            val ids = listOfNotNull(map[a]?.personId, map[b]?.personId)
            val person = ids.firstOrNull() ?: ++lastPerson
            map.mapValues { (id, c) -> if (id == a || id == b || c.personId in ids) c.copy(personId = person) else c }
        }
    }

    override suspend fun separate(id: String) {
        val person = creators.value[id]?.personId ?: return
        val others = creators.value.values.filter { it.personId == person && it.id != id }
        creators.update { map -> map + (id to map.getValue(id).copy(personId = null)) }
        questions.update { map -> map + others.map { pair(id, it.id) to Question(MatchStrength.NAME, same = false) } }
    }

    override fun observeSites(creatorIds: Set<String>): Flow<List<CreatorSite>> =
        sites.map { list -> list.filter { it.creatorId in creatorIds } }.distinctUntilChanged()

    /** Adds the sites, or replaces one with the same creator and domain (the table's unique key). */
    override suspend fun putSites(creatorId: String, sites: List<CreatorSite>) = synchronized(lock) {
        this.sites.update { list ->
            sites.fold(list) { acc, site ->
                val old = acc.find { it.creatorId == creatorId && it.domain.equals(site.domain, ignoreCase = true) }
                val row = site.copy(id = old?.id ?: ++lastSite, creatorId = creatorId)
                acc.filterNot { it.id == old?.id } + row
            }
        }
    }

    override suspend fun deleteSite(id: Long) = sites.update { list -> list.filterNot { it.id == id } }
}
