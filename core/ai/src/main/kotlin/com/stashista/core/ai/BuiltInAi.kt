package com.stashista.core.ai

import com.stashista.core.model.AiItem
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiProvider
import com.stashista.core.model.AiReply
import com.stashista.core.model.AiRequest
import com.stashista.core.model.AiStop
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import kotlin.random.Random

/** A few numbers kept between app starts: times and counts, never a key or a link. 0 = never written. */
interface AiNotes {
    fun get(name: String): Long
    fun put(name: String, value: Long)
}

/** Fair use on one phone, for the built-in keys only. A person's own key has no such limit. */
internal const val BUILT_IN_LINKS_A_DAY = 20
internal const val BUILT_IN_LINKS_A_MINUTE = 5

/**
 * The built-in keys: one company after the other until one answers. Groq is always first. Every phone draws its own order of the
 * others and keeps it, so they share what Groq cannot take.
 *
 * Several keys of one company belong to one account and share its limits. So a rejected key is set aside and the next key of that
 * company is used, but a reached limit rests the company with all its keys and the next company is used. Where the company gives each
 * model its own limit ([AiService.limitsPerModel]), its next model comes first, with the same key. Never move to another key because
 * of a limit: that would be getting around it. Rests always get a random extra so the phones do not all come back in the
 * same second.
 *
 * One request at a time per phone. Nothing here is thrown away when no company is left: the caller keeps the links queued.
 */
internal class BuiltInAi(
    keys: List<CompanyKey>,
    private val notes: AiNotes,
    private val now: () -> Long,
    private val today: () -> String,
    private val random: Random = Random.Default,
    private val providerOf: (CompanyKey) -> AiProvider,
) {
    private class Company(val service: AiService, val keys: List<Pair<CompanyKey, AiProvider>>, val pace: Pace)

    private val companies = keys.groupBy { it.service }.map { (service, own) -> Company(service, own.map { it to providerOf(it) }, Pace(service, now)) }
    private val lock = Mutex()

    val available get() = companies.isNotEmpty()
    val names get() = companies.flatMap { it.service.companies }

    fun any(allowed: (AiService) -> Boolean) = companies.any { allowed(it.service) }

    /** This phone's order. It stays the same between starts; a new one is drawn only when the app's data is cleared. */
    internal fun order(): List<AiService> {
        var seed = notes.get("seed")
        if (seed == 0L) {
            seed = random.nextLong(1, Long.MAX_VALUE)
            notes.put("seed", seed)
        }
        return companies.map { it.service }.shuffled(Random(seed)).sortedBy { it != AiService.GROQ }
    }

    /** Sends at most what fair use allows of [items]. [count] = the person's own daily limit; it is asked before every send. */
    suspend fun ask(
        job: AiJob,
        items: List<AiItem>,
        folders: List<String>,
        allowed: (AiService) -> Boolean, // companies the person agreed to
        count: suspend (AiProvider) -> Boolean,
        used: suspend (AiProvider, Int) -> Unit,
    ): Asked =
        lock.withLock {
            fairUseStop()?.let { return Asked(emptyMap(), null, it) }
            val part = items.take(linksFree())
            val system = AiPrompts.system(job)
            val user = AiPrompts.user(job, part, folders)
            var earliest: Long? = null
            fun waitFor(time: Long) { earliest = minOf(earliest ?: Long.MAX_VALUE, time) }
            fun rest(name: String, until: Long) { notes.put("rest:$name", until); waitFor(until) }
            var offline = false
            var answered = false
            companies@ for (company in order().filter(allowed).map { s -> companies.first { it.service == s } }) {
                val id = company.service.id
                models@ for (model in company.service.models) {
                    val place = "$id/$model"
                    val perModel = company.service.limitsPerModel
                    val request = AiRequest(
                        model, system, user, ModelPick.maxTokens(job, model, part.size), ModelPick.jsonMode(job), ModelPick.temperature(job),
                    )
                    val tokens = Pace.estimate(request)
                    for ((key, provider) in company.keys) {
                        val limit = maxOf(restOf(id), if (perModel) restOf(place) else 0, company.pace.freeAt(model, tokens))
                        if (limit > now()) {
                            waitFor(limit)
                            if (perModel && restOf(id) <= now()) continue@models else continue@companies
                        }
                        // 32 bits of a long random key: enough to tell the keys apart, useless to anyone who reads it.
                        val keyPlace = "$id#${key.secret.hashCode()}"
                        val free = maxOf(restOf(place), restOf(keyPlace))
                        if (free > now()) {
                            waitFor(free)
                            continue
                        }
                        val slot = company.pace.book(model, tokens) ?: continue@companies
                        if (!count(provider)) return Asked(emptyMap(), null, AiStop.DailyLimit)
                        val reply = provider.complete(key.secret, request) { count(provider) }
                        company.pace.done(slot, reply)
                        when (reply) {
                            is AiReply.Ok -> {
                                useLinks(part.size)
                                listOf(id, place, keyPlace).forEach { notes.put("fails:$it", 0) }
                                used(provider, reply.value.tokens)
                                val checked = AiAnswerCheck.check(job, reply.value.text, part, folders)
                                if (checked.isNotEmpty()) {
                                    return Asked(checked, model, if (part.size < items.size) fairUseStop() ?: AiStop.Resting(now()) else null, part.size)
                                }
                                answered = true
                                continue@companies // an unusable answer: another company may do better
                            }
                            AiReply.BadAnswer -> {
                                answered = true // no rest: one odd page must not switch a company off for the next links
                                continue@companies
                            }
                            AiReply.Offline -> {
                                offline = true // perhaps only this company cannot be reached
                                continue@companies
                            }
                            is AiReply.RateLimited -> {
                                val limited = if (perModel) place else id
                                rest(limited, if (reply.known) spread(reply.until) else growing(limited))
                                if (perModel) continue@models else continue@companies
                            }
                            AiReply.ServerError -> {
                                rest(place, growing(place))
                                continue@companies
                            }
                            AiReply.ModelUnavailable -> {
                                rest(place, now() + DAY_MS)
                                continue@models
                            }
                            // The next key. A day, not for ever: the company may have had a bad hour. Forbidden may be the network, so it starts short.
                            AiReply.KeyRejected -> rest(keyPlace, now() + DAY_MS)
                            AiReply.Forbidden -> rest(keyPlace, growing(keyPlace))
                        }
                    }
                }
            }
            val stop = when {
                answered -> null // the caller counts an attempt, so a page no model can handle leaves the queue
                offline -> AiStop.Offline
                else -> AiStop.Resting(earliest ?: (now() + FIRST_WAIT_MS))
            }
            Asked(emptyMap(), null, stop, part.size)
        }

    /** A time further away than any rest can be comes from a changed clock and does not count. */
    private fun restOf(name: String) = notes.get("rest:$name").takeIf { it - now() <= DAY_MS + 600_000 } ?: 0

    /** 1, 2, 4 … minutes up to 6 hours after failures in a row, each between half and one and a half times that. */
    private fun growing(place: String): Long {
        val fails = notes.get("fails:$place").coerceIn(0, 20)
        notes.put("fails:$place", fails + 1)
        val wait = (FIRST_WAIT_MS shl fails.toInt()).coerceAtMost(LONGEST_WAIT_MS)
        return now() + wait / 2 + random.nextLong(wait)
    }

    /** The time the company named, plus up to a tenth of the wait (10 minutes at most). */
    private fun spread(until: Long): Long {
        val wait = (until - now()).coerceAtLeast(1_000)
        return now() + wait + random.nextLong((wait / 10).coerceIn(1, 600_000))
    }

    // Fair use. Counted when a company answered, so refusals cost the person nothing.

    private fun usedToday() = if (notes.get("day") == day()) notes.get("dayLinks").toInt() else 0

    /** The minute starts again only 60 s after the last use, so no 60 seconds ever hold more than the limit. */
    private fun usedThisMinute() = if (now() - notes.get("lastUse") in 0 until Pace.MINUTE_MS) notes.get("minuteLinks").toInt() else 0

    private fun linksFree() =
        minOf(BUILT_IN_LINKS_A_DAY - usedToday(), BUILT_IN_LINKS_A_MINUTE - usedThisMinute(), AiPrompts.MAX_ITEMS)

    private fun fairUseStop(): AiStop? = when {
        usedToday() >= BUILT_IN_LINKS_A_DAY -> AiStop.DailyLimit
        usedThisMinute() >= BUILT_IN_LINKS_A_MINUTE -> AiStop.Resting(notes.get("lastUse") + Pace.MINUTE_MS)
        else -> null
    }

    private fun useLinks(n: Int) {
        val dayLinks = usedToday() + n
        val minuteLinks = usedThisMinute() + n
        notes.put("day", day())
        notes.put("dayLinks", dayLinks.toLong())
        notes.put("lastUse", now())
        notes.put("minuteLinks", minuteLinks.toLong())
    }

    private fun day() = LocalDate.parse(today()).toEpochDay()

    private companion object {
        const val DAY_MS = 86_400_000L
        const val FIRST_WAIT_MS = 60_000L
        const val LONGEST_WAIT_MS = 6 * 3_600_000L
    }
}
