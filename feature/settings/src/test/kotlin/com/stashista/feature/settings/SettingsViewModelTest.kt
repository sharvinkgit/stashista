package com.stashista.feature.settings

import com.stashista.core.model.Load
import com.stashista.core.model.ThemeMode
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.FakeSettingsRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsViewModelTest {
    @Test fun settingsNullBeforeFirstReadMeansSystemTheme() = runBlocking {
        val vm = SettingsViewModel(FakeAppServices(settings = FakeSettingsRepository(null)))
        val job = launch { vm.state.collect {} }
        assertEquals(ThemeMode.SYSTEM, vm.state.value.settings.themeMode)
        job.cancel()
    }

    @Test fun statsAreReadyOnceTheLibraryIsRead() = runBlocking {
        val services = FakeAppServices().also { (it.links as FakeLinkRepository).update { sampleLinks } }
        val vm = SettingsViewModel(services)
        val job = launch { vm.state.collect {} }
        settle { vm.state.value.stats is Load.Ready }
        assertEquals(6, ((vm.state.value.stats) as Load.Ready).value.links)
        job.cancel()
    }
}
