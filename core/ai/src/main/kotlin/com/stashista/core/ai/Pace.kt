package com.stashista.core.ai

import com.stashista.core.model.AiReply
import com.stashista.core.model.AiRequest
import com.stashista.core.model.AiText

/**
 * What this phone sent to one company in the last minute, per model and in memory, so it stays under the published
 * per-minute limits instead of collecting refusals. A company's daily limit is not counted here: every phone and key of the
 * account shares it, so only the company's own answer (429 and its reset time) can tell.
 */
internal class Pace(private val service: AiService, private val now: () -> Long) {
    class Slot internal constructor(internal val at: Long, internal var tokens: Int)

    private val sent = HashMap<String, ArrayDeque<Slot>>()

    /** Books a place for a request of [tokens], or null when it must wait until [freeAt]. */
    @Synchronized
    fun book(model: String, tokens: Int): Slot? =
        if (freeAt(model, tokens) > now()) null else Slot(now(), tokens).also { sent.getOrPut(model) { ArrayDeque() }.addLast(it) }

    /** When a request of [tokens] may go. One request larger than the whole minute may go when nothing else was sent. */
    @Synchronized
    fun freeAt(model: String, tokens: Int): Long {
        val recent = sent[model] ?: return now()
        while (recent.isNotEmpty() && now() - recent.first().at !in 0 until MINUTE_MS) recent.removeFirst() // also after a clock change
        var count = recent.size
        var used = recent.sumOf { it.tokens }
        var at = now()
        for (slot in recent) {
            val fits = count < service.requestsPerMinute && (service.tokensPerMinute == null || used + tokens <= service.tokensPerMinute)
            if (fits) break
            count--
            used -= slot.tokens
            at = slot.at + MINUTE_MS
        }
        return at
    }

    /** Replaces the estimate with what the answer says was used; a request without an answer used no tokens. */
    @Synchronized
    fun done(slot: Slot, reply: AiReply<AiText>) {
        slot.tokens = if (reply is AiReply.Ok) reply.value.tokens.takeIf { it > 0 } ?: slot.tokens else 0
    }

    companion object {
        const val MINUTE_MS = 60_000L

        fun estimate(r: AiRequest) = (r.system.length + r.user.length) / 3 + r.maxTokens
    }
}
