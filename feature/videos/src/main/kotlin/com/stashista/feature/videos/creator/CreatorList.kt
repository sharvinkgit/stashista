package com.stashista.feature.videos.creator

import androidx.lifecycle.SavedStateHandle
import com.stashista.core.model.Creator
import com.stashista.core.model.LinkItem
import com.stashista.core.model.StepRange
import com.stashista.core.model.StepScale
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.Shelves
import com.stashista.core.ui.shelf.creatorLookup

/*
 * Pure rules of the creator list and profile. The follower logic is copied from :feature:folders.
 */

/** The page of videos without a creator. */
internal const val UNKNOWN_CREATOR = "unknown"

/**
 * One row: a creator, creators joined as one person, a typed name, or (key null) the videos without a creator.
 * [videos] are newest first.
 */
internal data class Person(val key: String?, val name: String, val creators: List<Creator>, val videos: List<LinkItem>) {
    /** What `openCreator` gets. A typed name has no creator row, so its key goes. */
    val id: String get() = creators.firstOrNull()?.id ?: key ?: UNKNOWN_CREATOR
    val followers: Long? get() = creators.mapNotNull { it.followers }.maxOrNull()
    val apps: List<String> get() = videos.groupingBy(Shelves::sourceOf).eachCount().entries.sortedByDescending { it.value }.map { it.key }
    val picture: String?
        get() = creators.firstNotNullOfOrNull { c -> c.avatarUrl?.takeIf { it.isNotBlank() } }
}

private val Creator.personKey: String get() = personId?.let { "person:$it" } ?: id

/** Everyone who made a saved video. */
internal fun people(links: List<LinkItem>, creators: List<Creator>): List<Person> {
    val refOf = creatorLookup(creators)
    val byKey = creators.sortedBy { it.id }.groupBy { it.personKey }
    return links.filter { Shelves.of(it) == Shelf.VIDEOS }
        .sortedByDescending { it.createdAt }
        .groupBy { refOf(it)?.key }
        .map { (key, videos) -> Person(key, refOf(videos.first())?.name.orEmpty(), byKey[key].orEmpty(), videos) }
}

/** The profile of [id]: a creator id, a typed name's key or [UNKNOWN_CREATOR]. A creator with no videos has a page too. */
internal fun findPerson(links: List<LinkItem>, creators: List<Creator>, id: String): Person? {
    val all = people(links, creators)
    all.find { p -> (p.key ?: UNKNOWN_CREATOR) == id || p.creators.any { it.id == id } }?.let { return it }
    val creator = creators.find { it.id == id } ?: return null
    val name = creator.displayName?.takeIf { it.isNotBlank() } ?: creator.handle
    return Person(creator.personKey, name, creators.filter { it.personKey == creator.personKey }, emptyList())
}

internal enum class CreatorSort { SAVED, FOLLOWERS, NAME }

private val ByName = compareBy<Person, String>(String.CASE_INSENSITIVE_ORDER) { it.name }

/** Unknown follower counts always come after known ones; "Creator not known" is last in every order. */
internal fun sortPeople(people: List<Person>, sort: CreatorSort): List<Person> {
    val unknownLast = compareBy<Person> { it.followers == null }
    val order: Comparator<Person> = when (sort) {
        CreatorSort.SAVED -> compareByDescending<Person> { it.videos.size }.then(unknownLast).thenByDescending { it.followers ?: 0L }.then(ByName)
        CreatorSort.FOLLOWERS -> unknownLast.thenByDescending { it.followers ?: 0L }.thenByDescending { it.videos.size }.then(ByName)
        CreatorSort.NAME -> ByName
    }
    return people.sortedWith(compareBy<Person> { it.key == null }.then(order))
}

/** The stops of the follower slider, or null while nobody has a known count above zero. */
internal fun followerScale(people: List<Person>): StepRange? = StepRange.of(people.maxOfOrNull { it.followers ?: 0L }?.toDouble() ?: 0.0)

/** The App and Followers chips. Unknown counts stay while the low handle is at zero. */
internal fun filterPeople(people: List<Person>, app: String?, range: StepRange?): List<Person> = people.filter { person ->
    (app == null || person.apps.any { it.equals(app, ignoreCase = true) }) &&
        (range == null || range.isFull || person.followers?.let { range.keeps(it.toDouble()) } ?: (range.low == 0))
}

/** The slider handles as follower counts, so they survive a restart and a change of stops. */
internal data class KeptFollowers(val low: Double, val high: Double, val highAtEnd: Boolean) {
    fun on(stops: List<Double>): StepRange {
        val last = stops.lastIndex
        var l = StepScale.nearestIndex(stops, low)
        var h = if (highAtEnd) last else StepScale.nearestIndex(stops, high)
        if (l >= h) { if (h == last) l = h - 1 else h = l + 1 }
        return StepRange(stops, l, h)
    }

    companion object {
        private const val LOW = "low"
        private const val HIGH = "high"
        private const val AT_END = "atEnd"

        fun of(r: StepRange) = KeptFollowers(r.stops[r.low], r.stops[r.high], r.high == r.stops.lastIndex)

        fun from(saved: SavedStateHandle): KeptFollowers? {
            val low = saved.get<Double>(LOW) ?: return null
            val high = saved.get<Double>(HIGH) ?: return null
            return KeptFollowers(low, high, saved.get<Boolean>(AT_END) == true)
        }

        fun keep(saved: SavedStateHandle, kept: KeptFollowers?) {
            saved[LOW] = kept?.low
            saved[HIGH] = kept?.high
            saved[AT_END] = kept?.highAtEnd
        }
    }
}
