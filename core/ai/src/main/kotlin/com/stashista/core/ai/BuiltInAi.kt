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
 * The built-in keys: one company after the other until one answers. Every phone starts at a random company and keeps that
 * order, so hundreds of phones do not all begin with the same one. A company that refuses rests until the time it names, or for
 * a growing time, always with a random extra so the phones do not all come back in the same second.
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
    private class Company(val key: CompanyKey, val provider: AiProvider, val pace: Pace)

    private val companies = keys.distinctBy { it.service }.map { Company(it, providerOf(it), Pace(it.service, now)) }
    private val lock = Mutex()

    val available get() = companies.isNotEmpty()
    val names get() = companies.flatMap { it.key.service.companies }

    fun any(allowed: (AiService) -> Boolean) = companies.any { allowed(it.key.service) }

    /** This phone's order. It stays the same between starts; a new one is drawn only when the app's data is cleared. */
    internal fun order(): List<AiService> {
        var seed = notes.get("seed")
        if (seed == 0L) {
            seed = random.nextLong(1, Long.MAX_VALUE)
            notes.put("seed", seed)
        }
        return companies.map { it.key.service }.shuffled(Random(seed))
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
            var offline = false
            var answered = false
            for (company in order().filter(allowed).map { s -> companies.first { it.key.service == s } }) {
                val id = company.key.service.id
                for (model in company.key.service.models) {
                    val place = "$id/$model"
                    val request = AiRequest(
                        model, system, user, ModelPick.maxTokens(job, model, part.size), ModelPick.jsonMode(job), ModelPick.temperature(job),
                    )
                    val tokens = Pace.estimate(request)
                    val free = maxOf(rest(id), rest(place), company.pace.freeAt(model, tokens))
                    val slot = if (free > now()) null else company.pace.book(model, tokens)
                    if (slot == null) {
                        earliest = minOf(earliest ?: Long.MAX_VALUE, free)
                        continue
                    }
                    if (!count(company.provider)) return Asked(emptyMap(), null, AiStop.DailyLimit)
                    val reply = company.provider.complete(company.key.secret, request) { count(company.provider) }
                    company.pace.done(slot, reply)
                    val rest = when (reply) {
                        is AiReply.Ok -> {
                            useLinks(part.size)
                            notes.put("fails:$place", 0)
                            used(company.provider, reply.value.tokens)
                            val checked = AiAnswerCheck.check(job, reply.value.text, part, folders)
                            if (checked.isNotEmpty()) {
                                return Asked(checked, model, if (part.size < items.size) fairUseStop() ?: AiStop.Resting(now()) else null)
                            }
                            answered = true
                            break // an unusable answer: another company may do better
                        }
                        AiReply.BadAnswer -> {
                            answered = true // no rest: one odd page must not switch a company off for the next links
                            break
                        }
                        AiReply.Offline -> {
                            offline = true // perhaps only this company cannot be reached
                            break
                        }
                        is AiReply.RateLimited -> if (reply.known) spread(reply.until) else growing(place)
                        AiReply.ServerError -> growing(place)
                        AiReply.ModelUnavailable -> now() + DAY_MS
                        AiReply.KeyRejected -> now() + DAY_MS // a day, not for ever: the company may have had a bad hour
                    }
                    notes.put(if (reply == AiReply.KeyRejected) "rest:$id" else "rest:$place", rest)
                    earliest = minOf(earliest ?: Long.MAX_VALUE, rest)
                    if (reply == AiReply.KeyRejected || reply == AiReply.ServerError) break // the next company, not the same one again
                }
            }
            val stop = when {
                answered -> null // the caller counts an attempt, so a page no model can handle leaves the queue
                offline -> AiStop.Offline
                else -> AiStop.Resting(earliest ?: (now() + FIRST_WAIT_MS))
            }
            Asked(emptyMap(), null, stop)
        }

    /** A time further away than any rest can be comes from a changed clock and does not count. */
    private fun rest(name: String) = notes.get("rest:$name").takeIf { it - now() <= DAY_MS + 600_000 } ?: 0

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
