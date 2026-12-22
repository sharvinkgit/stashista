package com.stashista.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.AppSettings
import com.stashista.core.model.Failure
import com.stashista.core.model.Load
import com.stashista.core.model.Outcome
import com.stashista.core.model.ProcessingState
import com.stashista.core.model.RefreshState
import com.stashista.core.ui.asLoad
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch

internal data class SettingsState(
    val settings: AppSettings = AppSettings(),
    val stats: Load<LibraryStats> = Load.Loading,
    val refresh: RefreshState = RefreshState(),
    val processing: ProcessingState = ProcessingState(),
    val rechecking: Boolean = false,
)

/** One short message after a tool was tapped. The screen turns it into words. */
internal sealed interface SettingsNotice {
    data object PricesBusy : SettingsNotice
    data class PricesStarted(val missing: Int) : SettingsNotice
    data object ProcessingBusy : SettingsNotice
    data class ProcessingStarted(val pending: Int) : SettingsNotice
    data class RecheckDone(val fixed: Int) : SettingsNotice
    data class RecheckFailed(val reason: Failure) : SettingsNotice
    data object SaveFailed : SettingsNotice
    data object NoScreenLock : SettingsNotice
}

internal interface SettingsActions {
    fun change(edit: (AppSettings) -> AppSettings)
    fun retry()
    fun refreshPrices()
    fun recheck()
    fun processPending()
    fun noticeShown()
}

/** Settings state over [AppServices] only. Nothing here is secret, so nothing is kept in saved state. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SettingsViewModel(private val services: AppServices) : ViewModel(), SettingsActions {
    private val reload = MutableStateFlow(0)
    private val rechecking = MutableStateFlow(false)
    val notice = MutableStateFlow<SettingsNotice?>(null)

    private val stats = reload.flatMapLatest {
        combine(
            services.links.observeAll().asLoad(),
            services.folders.observeAll().catch { emit(emptyList()) },
            services.pending.observeCount().catch { emit(0) },
        ) { links, folders, pending ->
            when (links) {
                is Load.Ready -> Load.Ready(libraryStats(links.value, folders, pending))
                is Load.Failed -> links
                Load.Loading -> Load.Loading
            }
        }
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<SettingsState> = combine(
        stats, services.settings.settings, services.prices.state, services.pipeline.state, rechecking,
    ) { stats, settings, refresh, processing, busy ->
        SettingsState(settings ?: AppSettings(), stats, refresh, processing, busy)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsState())

    override fun change(edit: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            try {
                services.settings.update(edit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice.value = SettingsNotice.SaveFailed
            }
        }
    }

    override fun retry() { reload.update { it + 1 } }

    override fun refreshPrices() {
        val missing = (state.value.stats as? Load.Ready)?.value?.missingPrices ?: 0
        notice.value = if (services.prices.refresh(null)) SettingsNotice.PricesStarted(missing) else SettingsNotice.PricesBusy
    }

    override fun processPending() {
        val pending = (state.value.stats as? Load.Ready)?.value?.pending ?: 0
        notice.value = if (services.pipeline.processNow()) SettingsNotice.ProcessingStarted(pending) else SettingsNotice.ProcessingBusy
    }

    override fun recheck() {
        if (!rechecking.compareAndSet(false, true)) return
        viewModelScope.launch {
            notice.value = try {
                when (val r = services.tools.recheckCategories()) {
                    is Outcome.Ok -> SettingsNotice.RecheckDone(r.value)
                    is Outcome.Failed -> SettingsNotice.RecheckFailed(r.reason)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SettingsNotice.RecheckFailed(Failure.STORAGE)
            } finally {
                rechecking.value = false
            }
        }
    }

    override fun noticeShown() { notice.value = null }
}
