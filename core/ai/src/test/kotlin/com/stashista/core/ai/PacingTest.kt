package com.stashista.core.ai

import com.stashista.core.model.AiLimits
import com.stashista.core.model.AiReply
import com.stashista.core.model.AiStop
import com.stashista.core.model.AiText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PacingTest {
    private var time = NOW
    private val pace = Pace(AiService.GROQ) { time }

    @Test
    fun atMostNineRequestsAndSevenAndAHalfThousandTokensInAMinutePerModel() {
        repeat(9) { assertNotNull(pace.book("a", 100)); time += 1_000 }
        assertNull(pace.book("a", 100))
        assertEquals(NOW + 60_000, pace.freeAt("a", 100))
        assertNotNull(pace.book("b", 7_000)) // another model has its own limit
        assertNull(pace.book("b", 600))
        time = NOW + 60_000
        assertNotNull(pace.book("a", 100))
    }

    @Test
    fun theRealNumberReplacesTheEstimateAndARefusalCostsNoTokens() {
        val slot = pace.book("a", 12_000)!! // larger than a minute, but nothing else was sent
        assertNull(pace.book("a", 5_000))
        pace.done(slot, AiReply.Ok(AiText("x", 2_000), AiLimits()))
        val refused = pace.book("a", 5_000)!!
        pace.done(refused, AiReply.RateLimited(0))
        assertNotNull(pace.book("a", 5_000))
    }

    @Test
    fun waitingForTheMinuteSendsAndCountsNothing() = runTest {
        val rig = Rig(secrets = listOf("own")) { _, _, _ -> ok(results("""{"n":1,"title":"Good page"}"""), tokens = 7_000) }
        repeat(3) { rig.run(listOf(item(it + 1L))) } // one per model
        assertEquals(3, rig.provider.calls.size)
        assertEquals(AiStop.Resting(NOW + 60_000), rig.run(listOf(item(9))).stop)
        assertEquals(3, rig.provider.calls.size)
        assertEquals(3, rig.store.observeRequests(DAY).first())
    }
}
