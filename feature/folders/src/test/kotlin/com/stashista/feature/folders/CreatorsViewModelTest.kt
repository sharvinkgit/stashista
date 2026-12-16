package com.stashista.feature.folders

import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import com.stashista.core.model.CreatorSort
import com.stashista.core.model.Load
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class CreatorsViewModelTest {
    private val people = listOf(
        creator("ana", followers = 3_000_000), creator("bo", followers = 1_000), creator("cy", followers = 50_000),
        creator("di", followers = 20), creator("ed", followers = null),
    )

    private fun services() = FakeAppServices().also { s ->
        runBlocking {
            people.forEach { s.creators.upsert(it) }
            (s.links as FakeLinkRepository).update { people.mapIndexed { i, c -> link(i + 1L, "P$i", creatorId = c.id) } }
        }
    }

    @Test fun searchSortAndSliderComeBackFromSavedState_i07_i08() = runBlocking {
        val handle = SavedStateHandle()
        val first = CreatorsViewModel(services(), "Instagram", handle)
        first.setQuery("o")
        first.setSort(CreatorSort.NAME)
        val scale = followerScale(people.map { com.stashista.core.model.CreatorRow(it, 1) })!!
        first.setRange(scale.withLow(2))

        // A new ViewModel over the same saved state, as after the process was killed.
        val second = CreatorsViewModel(services(), "Instagram", handle)
        val job = launch { second.view.collect {} }
        var state = second.view.value.state
        var tries = 0
        while (tries++ < 200 && !(state.rows is Load.Ready && state.followers != null)) {
            shadowOf(Looper.getMainLooper()).idleFor(300, java.util.concurrent.TimeUnit.MILLISECONDS)
            state = second.view.value.state
            delay(25)
        }
        job.cancel()
        assertEquals("o", second.query.value)
        assertEquals(CreatorSort.NAME, state.sort)
        assertEquals(2, state.followers!!.scale.low)
        assertTrue(state.followers!!.scale.high == state.followers!!.scale.stops.lastIndex)
    }

    @Test fun theFirstThreeCreatorPhotosGoToTheUsersCard_d31() = runBlocking {
        val vm = FoldersViewModel(services())
        val images = vm.creatorImages("Instagram").first()
        assertEquals(listOf("https://img.example/ana.jpg", "https://img.example/cy.jpg", "https://img.example/bo.jpg"), images)
        assertNotNull(images.firstOrNull())
        assertEquals(emptyList<String?>(), vm.creatorImages("YouTube").first())
    }

    @Test fun anOpenPageFollowsARenameOfItselfOrAnyFolderAbove_d29() {
        assertEquals("Recipes", followRename("Cooking", "Cooking", "Recipes"))
        assertEquals("Recipes/Desserts/Cakes", followRename("Cooking/Desserts/Cakes", "cooking", "Recipes"))
        assertEquals("Cooking/Desserts", followRename("Cooking/Desserts", "Cook", "Recipes"))
        assertEquals("Cooking/Desserts", followRename("Cooking/Desserts", "Cooking/Dessert", "X"))
    }
}
