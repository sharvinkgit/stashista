package com.stashista.core.domain

import com.stashista.core.model.CanonicalKeys
import com.stashista.core.model.Creator
import com.stashista.core.model.CreatorMatch
import com.stashista.core.model.MatchStrength
import java.util.Locale

/**
 * Finds creators on different platforms who may be the same person (PARITY I05 keeps what is known; the answer is the
 * user's). Pure. Only pairs from different platforms; creators already joined as one person are skipped.
 *
 * STRONG: one public profile links to the other. NAME: equal handles or display names once `.` `_` `-` and spaces are removed,
 * or handles of 6 or more characters one edit apart.
 */
object CreatorMatcher {
    const val MAX_CREATORS = 2_000
    private const val MIN_NAME = 4
    private const val MIN_FUZZY_HANDLE = 6

    fun suggestions(all: List<Creator>): List<CreatorMatch> {
        val people = all.take(MAX_CREATORS)
        val found = LinkedHashMap<Pair<String, String>, CreatorMatch>()

        fun add(a: Creator, b: Creator, strength: MatchStrength) {
            if (a.platform == b.platform || a.id == b.id) return
            if (a.personId != null && a.personId == b.personId) return
            val key = if (a.id < b.id) a.id to b.id else b.id to a.id
            val old = found[key]
            if (old == null || (strength == MatchStrength.STRONG && old.strength != MatchStrength.STRONG)) {
                found[key] = CreatorMatch(a, b, strength)
            }
        }

        // STRONG: a bio link whose key is another creator's profile key
        val byProfile = people.groupBy { CanonicalKeys.keyOf(it.profileUrl) }.filterKeys { it.isNotEmpty() }
        for (a in people) for (link in a.bioLinks) {
            byProfile[CanonicalKeys.keyOf(link)]?.forEach { b -> add(a, b, MatchStrength.STRONG) }
        }

        // NAME: equal handle or equal long display name, grouped first
        groupAdd(people, { norm(it.handle) }, 1, ::add)
        groupAdd(people, { it.displayName?.let(::norm).orEmpty() }, MIN_NAME, ::add)

        // NAME: one edit apart, long handles only; the length check keeps the 4 million comparisons cheap
        val long = people.map { it to norm(it.handle) }.filter { it.second.length >= MIN_FUZZY_HANDLE }
        for (i in long.indices) for (j in i + 1 until long.size) {
            val (a, x) = long[i]
            val (b, y) = long[j]
            if (a.platform != b.platform && x != y && kotlin.math.abs(x.length - y.length) <= 1 && withinOneEdit(x, y)) {
                add(a, b, MatchStrength.NAME)
            }
        }
        return found.values.toList()
    }

    private fun groupAdd(
        people: List<Creator>, name: (Creator) -> String, minLength: Int, add: (Creator, Creator, MatchStrength) -> Unit,
    ) {
        for ((key, group) in people.groupBy(name)) {
            if (key.length < minLength || group.size < 2) continue
            for (i in group.indices) for (j in i + 1 until group.size) add(group[i], group[j], MatchStrength.NAME)
        }
    }

    internal fun norm(text: String): String =
        text.lowercase(Locale.ROOT).removePrefix("@").filterNot { it == '.' || it == '_' || it == '-' || it.isWhitespace() }

    /** Levenshtein distance of exactly 1 for strings that differ (insert, delete or change one character). */
    internal fun withinOneEdit(a: String, b: String): Boolean {
        if (a == b) return true
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        return when {
            a.length == b.length -> a.substring(i + 1) == b.substring(i + 1)
            a.length + 1 == b.length -> a.substring(i) == b.substring(i + 1)
            a.length == b.length + 1 -> a.substring(i + 1) == b.substring(i)
            else -> false
        }
    }
}
