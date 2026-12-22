package com.stashista.app

import com.stashista.core.model.SaveResult
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SavePipeline
import com.stashista.core.model.SaveSource
import com.stashista.core.model.fake.FakePendingRepository
import com.stashista.core.model.fake.FakeSavePipeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** PARITY C11 and C12. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class FloodGateTest {
    private var now = 0L
    private val pending = FakePendingRepository()
    private val pipeline = FakeSavePipeline(pending)
    private val box = IncomingBox(RuntimeEnvironment.getApplication(), CoroutineScope(Dispatchers.Unconfined), pipeline, FloodGate { now })

    private fun waiting() = runBlocking { pending.observeAll().first().map { it.url } }
    private fun link(n: Int) = Incoming.SaveUrl("https://example.org/$n", null, SaveSource.SHARE)
    private fun send(numbers: IntRange) = runBlocking { numbers.forEach { box.submit(link(it), since = 0) } }

    @Test fun twentyInTenSecondsPassAndTheWindowMoves() {
        val gate = FloodGate { now }
        repeat(20) { assertTrue(gate.admit()) }
        now = 9_999
        assertFalse(gate.admit())
        now = 10_000
        assertTrue(gate.admit())
        now = 19_998 // the refused one and the last one are still inside
        repeat(18) { assertTrue(gate.admit()) }
        assertFalse(gate.admit())
    }

    @Test fun linksOverTheLimitAreInTheQueueAndAreAskedAboutOnce() {
        send(1..20)
        assertEquals(0, box.extras)
        send(21..24)
        now = 60_000 // the question is still open: a later link joins it
        send(25..25)
        assertEquals(5, box.extras)
        assertEquals("nothing waits in memory only", 25, waiting().size)
        box.answer(keep = true)
        assertEquals(0, box.extras)
        assertEquals(25, waiting().size)
        send(26..45)
        assertEquals("after an answer it counts from the start", 0, box.extras)
    }

    @Test fun notKeepingThemTakesOutOnlyTheExtraOnes() {
        send(1..25)
        box.answer(keep = false)
        assertEquals((1..20).map { "https://example.org/$it" }.toSet(), waiting().toSet())
    }

    @Test fun openWithSavesAtOnceAndUndoTakesItBack() {
        box.openWith(link(1).copy(source = SaveSource.OPEN_WITH))
        assertEquals(1, waiting().size)
        assertEquals("Undo", box.toast!!.actionLabel)
        box.toast!!.onAction()
        assertEquals(0, waiting().size)
        assertEquals("Not saved", box.toast!!.text)
    }

    @Test fun openWithCutsALongTitleTo60_a13() {
        val known = object : SavePipeline by pipeline {
            override suspend fun submit(request: SaveRequest) = SaveResult.AlreadySaved(1, "x".repeat(60) + "tail")
        }
        val box = IncomingBox(RuntimeEnvironment.getApplication(), CoroutineScope(Dispatchers.Unconfined), known)
        box.openWith(link(1).copy(source = SaveSource.OPEN_WITH))
        assertTrue(box.toast!!.text.contains("x".repeat(60)))
        assertFalse(box.toast!!.text.contains("tail"))
    }
}
