package com.stashista.feature.add

import androidx.lifecycle.SavedStateHandle
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkPeek
import com.stashista.core.model.Outcome
import com.stashista.core.model.SaveResult
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeSavePipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AddStateTest {
    private val dispatcher = StandardTestDispatcher()
    private val services = FakeAppServices()
    private val pipeline = services.pipeline as FakeSavePipeline
    private val handle = SavedStateHandle()

    @Before fun main() = Dispatchers.setMain(dispatcher)

    @After fun reset() = Dispatchers.resetMain()

    private fun model() = AddViewModel(services, handle, worker = dispatcher, now = { 0 })

    private fun run(block: suspend TestScope.(AddViewModel) -> Unit) = runTest(dispatcher) { block(model()) }

    @Test fun aPeekNeverOverwritesWhatWasTyped() = run { vm ->
        pipeline.peekResult = Outcome.Ok(LinkPeek(title = "From the page", creatorName = "Page maker"))
        vm.type("https://www.youtube.com/watch?v=sample")
        dispatcher.scheduler.runCurrent() // recognised, the page not read yet
        vm.edit(Field.NAME, "My own name")
        advanceUntilIdle()
        val entry = vm.form.items.single()
        assertEquals("My own name", entry.name)
        assertEquals("Page maker", entry.creator)
    }

    @Test fun aNewTextCancelsThePeekAndTheTypedStateSurvivesARestart() = run { vm ->
        vm.type("https://example.com/first-page")
        dispatcher.scheduler.runCurrent()
        vm.type("https://example.com/second-page")
        advanceUntilIdle()
        assertEquals(listOf("https://example.com/second-page"), pipeline.peeked)
        vm.edit(Field.NAME, "Kept")
        assertEquals("Kept", model().form.items.single().name)
    }

    @Test fun hugeTextIsCut() = run { vm ->
        vm.type("word ".repeat(100_000))
        advanceUntilIdle()
        assertTrue(vm.form.text.length <= MAX_PASTE)
    }

    @Test fun severalLinksAreSubmittedOneByOneAndOneCanBeLeftOut() = run { vm ->
        vm.type("https://example.com/a-one https://example.com/b-two https://example.com/c-three")
        advanceUntilIdle()
        assertEquals(Step.Several, vm.form.step)
        vm.leaveOut(1)
        vm.addTag("food")
        vm.save()
        advanceUntilIdle()
        assertEquals(listOf("https://example.com/a-one", "https://example.com/c-three"), pipeline.submitted.map { it.url })
        assertTrue(pipeline.submitted.all { "Food" in it.extras.tags && it.title == null })
        assertEquals(2, vm.form.done?.added)
    }

    @Test fun alreadySavedIsSaidAndSaveAgainUpdatesTheOneRow() = run { vm ->
        services.links.save(
            LinkItem(
                url = "https://example.com/soup", canonicalKey = "x", title = "Old soup", domain = "example.com",
                category = LinkCategory.WEBSITE, folderPath = "Websites", createdAt = 1, updatedAt = 1,
            ),
        )
        vm.type("https://example.com/soup")
        advanceUntilIdle()
        assertEquals("Old soup", vm.form.items.single().duplicate?.title)
        assertEquals("Old soup", vm.form.items.single().name)

        vm.addTag("Dinner")
        vm.save()
        advanceUntilIdle()
        assertEquals(1, services.links.observeAll().first().size)
        assertTrue(services.links.get(1)!!.folderPath.endsWith("Dinner") || services.links.get(1)!!.tags.any { it.folderPath.endsWith("Dinner") })
        assertEquals(emptyList<String>(), vm.form.done?.undo)
        assertTrue(pipeline.submitted.isEmpty())
    }

    @Test fun theSaveItselfCanSayAlreadySaved() = run { vm ->
        pipeline.result = SaveResult.AlreadySaved(7, "Stored under another address")
        vm.type("https://example.com/short")
        advanceUntilIdle()
        vm.save()
        advanceUntilIdle()
        assertEquals("Stored under another address", vm.form.items.single().duplicate?.title)
        assertNull(vm.form.done)
    }

    @Test fun undoTakesBackWhatThisSaveMade() = run { vm ->
        vm.type("https://example.com/kite")
        advanceUntilIdle()
        vm.save()
        advanceUntilIdle()
        assertEquals(1, services.pending.observeAll().first().size)
        vm.undo()
        advanceUntilIdle()
        assertEquals(listOf("https://example.com/kite" to 0L), pipeline.cancelled)
        assertEquals(0, services.pending.observeAll().first().size)
        assertEquals(Step.Empty, vm.form.step)
    }

    @Test fun undoAlsoWorksForASavedNumber() = run { vm ->
        vm.type("Sample helper 00000 10009")
        advanceUntilIdle()
        vm.save()
        advanceUntilIdle()
        vm.undo()
        advanceUntilIdle()
        assertEquals(0, runBlocking { services.links.observeAll().first().size })
    }
}
