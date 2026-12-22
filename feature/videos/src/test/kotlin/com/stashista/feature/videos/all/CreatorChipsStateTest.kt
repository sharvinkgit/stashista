package com.stashista.feature.videos.all

import androidx.lifecycle.SavedStateHandle
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.feature.videos.creator.CreatorSort
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CreatorChipsStateTest {
    // Restored from CreatorsViewModelTest (commit 3e9cbe3): the chips survive the process being killed.
    @Test fun sortAndAppAreKeptInSavedState_i07() {
        val handle = SavedStateHandle()
        val vm = VideosViewModel(FakeAppServices(), handle)
        vm.setSort(CreatorSort.NAME)
        vm.setApp("YouTube")
        assertEquals("NAME", handle.get<String>("creatorSort"))
        assertEquals("YouTube", handle.get<String>("creatorApp"))
    }
}
