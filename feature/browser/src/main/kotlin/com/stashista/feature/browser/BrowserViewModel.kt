package com.stashista.feature.browser

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.HistoryEntry
import com.stashista.core.model.Load
import com.stashista.core.model.OpenWith
import com.stashista.core.model.Outcome
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.SaveSource
import com.stashista.core.model.UrlSafety
import com.stashista.core.ui.asLoad
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A one-time message under the page. */
internal sealed interface BrowserNotice {
    data object Saved : BrowserNotice
    data class AlreadySaved(val title: String) : BrowserNotice
    data object OpenPageFirst : BrowserNotice
    data object OpenFormFirst : BrowserNotice
    data object NoDetails : BrowserNotice
    data object NoFields : BrowserNotice
    data class Filled(val count: Int) : BrowserNotice
    data object HttpsOnly : BrowserNotice
    data object PageChanged : BrowserNotice
    data object TooLarge : BrowserNotice
    data object NoApp : BrowserNotice
    data object LinkCopied : BrowserNotice
    data object HistoryCleared : BrowserNotice
    data object DownloadNoApp : BrowserNotice
    data object DownloadBad : BrowserNotice
    data object NoFilePicker : BrowserNotice
    data object PageCrashed : BrowserNotice
    data class Problem(val reason: Failure) : BrowserNotice
}

/** Fill as the screen sees it. */
internal sealed interface FillUi {
    data object Idle : FillUi
    data object Working : FillUi
    data class Preview(val preview: FillPreview) : FillUi
}

/**
 * Browser, history and Fill over [AppServices] only. The WebView stays in the screen; Fill gets it as a [FillPage] for
 * each tap. The last page and whether history was open survive process death (PARITY K06).
 */
internal class BrowserViewModel(
    private val services: AppServices,
    private val saved: SavedStateHandle = SavedStateHandle(),
    initialUrl: String? = null,
    startWithHistory: Boolean = false,
) : ViewModel() {

    /** Where the page starts: the last page, else the address it was opened with. Must pass [UrlSafety]. */
    val startUrl: String? = (saved.get<String>(LAST_URL) ?: initialUrl)?.let { UrlSafety.parse(it.trim())?.url }

    val showHistory = MutableStateFlow(saved.get<Boolean>(SHOW_HISTORY) ?: startWithHistory)
    val fill = MutableStateFlow<FillUi>(FillUi.Idle)
    val external = MutableStateFlow<ExternalTarget?>(null)
    val notice = MutableStateFlow<BrowserNotice?>(null)

    private val reload = MutableStateFlow(0)

    /** Up to 12 recent pages for the start page (PARITY K04). */
    val recent: StateFlow<List<HistoryEntry>> = services.history.observeRecent(60)
        .map { list -> list.distinctBy { it.url }.take(12) }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The newest 500 (PARITY K13, K14). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val history: StateFlow<Load<List<HistoryEntry>>> = reload
        .flatMapLatest { services.history.observeRecent().asLoad() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Load.Loading)

    fun setShowHistory(show: Boolean) {
        showHistory.value = show
        saved[SHOW_HISTORY] = show
    }

    fun noticeShown() { notice.value = null }

    /** A page finished loading: remember it for a restart and record it in history. */
    fun pageLoaded(url: String, title: String) {
        // A user name or password in the address is never kept in history.
        val safe = UrlSafety.withoutUserInfo(url)?.url ?: return
        saved[LAST_URL] = safe
        launchSafely { services.history.record(safe, cleanTitle(title).ifBlank { null }) }
    }

    /** The address the user typed or tapped, as a page to load; null = nothing to load. */
    fun addressToLoad(input: String): String? = AddressInput.resolve(input)?.also {
        saved[LAST_URL] = it
        setShowHistory(false)
    }

    fun save(url: String, title: String) {
        if (UrlSafety.withoutUserInfo(url) == null) {
            notice.value = BrowserNotice.OpenPageFirst
            return
        }
        launchSafely {
            notice.value = when (val r = services.pipeline.submit(SaveRequest(url, SaveSource.BROWSER, cleanTitle(title).ifBlank { null }))) {
                SaveResult.Queued, SaveResult.AlreadyWaiting, is SaveResult.Saved -> BrowserNotice.Saved
                is SaveResult.AlreadySaved -> BrowserNotice.AlreadySaved(cleanTitle(r.title))
                SaveResult.NotALink -> BrowserNotice.OpenPageFirst
                is SaveResult.Failed -> BrowserNotice.Problem(r.reason)
            }
        }
    }

    /** Leaves the browser through [services.opener], which accepts only safe web links. */
    fun openExternal(url: String) {
        check(services.opener.open(url, OpenWith.EXTERNAL_BROWSER))
    }

    fun share(url: String, title: String) {
        check(services.opener.sharePlain(url, cleanTitle(title).ifBlank { null }))
    }

    /** A page download: handed to another app as a plain web link (PARITY K09). */
    fun download(url: String) {
        notice.value = when (val r = services.opener.open(url, OpenWith.EXTERNAL_BROWSER)) {
            is Outcome.Ok -> null
            is Outcome.Failed -> if (r.reason == Failure.INVALID_LINK) BrowserNotice.DownloadBad else BrowserNotice.DownloadNoApp
        }
    }

    fun show(n: BrowserNotice) { notice.value = n }

    // --- Other apps (PARITY K08) ---

    /** The page asked to open another app after a tap. Nothing starts until the user answers. */
    fun askExternal(target: ExternalTarget) { external.value = target }

    fun dismissExternal() { external.value = null }

    /** The user said Open. Returns a web fallback to load here, if that is what is left. */
    fun confirmExternal(start: (android.content.Intent) -> Boolean): String? {
        val target = external.value ?: return null
        external.value = null
        return when (val r = ExternalLinks.open(target, start)) {
            ExternalResult.Opened -> null
            is ExternalResult.LoadFallback -> r.url
            ExternalResult.NotFound -> null.also { notice.value = BrowserNotice.NoApp }
        }
    }

    // --- Fill (PARITY K11, K12) ---

    /** Step 1, after the user tapped Fill: list the fields (no personal data goes to the page) and build the preview. */
    fun startFill(page: FillPage, hasPage: Boolean) {
        if (fill.value != FillUi.Idle) return
        if (!hasPage) {
            notice.value = BrowserNotice.OpenFormFirst
            return
        }
        fill.value = FillUi.Working
        viewModelScope.launch {
            val details = try {
                services.personalDetails.observe().first().fields
            } catch (e: CancellationException) {
                fill.value = FillUi.Idle
                throw e
            } catch (e: Exception) {
                fill.value = FillUi.Idle
                notice.value = BrowserNotice.Problem(Failure.STORAGE)
                return@launch
            }
            when (val step = Filler.prepare(page, details)) {
                is FillStep.Ready -> fill.value = FillUi.Preview(step.preview)
                is FillStep.Stopped -> stop(step.why)
                is FillStep.Filled -> fill.value = FillUi.Idle
            }
        }
    }

    fun setTicked(index: Int, ticked: Boolean) = fill.update { ui ->
        if (ui !is FillUi.Preview) ui
        else FillUi.Preview(ui.preview.copy(items = ui.preview.items.map { if (it.index == index) it.copy(ticked = ticked) else it }))
    }

    fun cancelFill() { fill.value = FillUi.Idle }

    /** Step 2, after the user tapped Fill in the preview: send only the ticked values to the same page. */
    fun confirmFill(page: FillPage) {
        val preview = (fill.value as? FillUi.Preview)?.preview ?: return
        if (preview.items.none { it.ticked }) return
        fill.value = FillUi.Working
        viewModelScope.launch {
            try {
                when (val step = Filler.fill(page, preview)) {
                    is FillStep.Filled -> {
                        fill.value = FillUi.Idle
                        notice.value = if (step.count == 0) BrowserNotice.NoFields else BrowserNotice.Filled(step.count)
                    }
                    is FillStep.Stopped -> stop(step.why)
                    is FillStep.Ready -> fill.value = FillUi.Idle
                }
            } finally {
                if (fill.value == FillUi.Working) fill.value = FillUi.Idle
            }
        }
    }

    private fun stop(why: FillStop) {
        fill.value = FillUi.Idle
        notice.value = when (why) {
            FillStop.NO_PAGE -> BrowserNotice.OpenFormFirst
            FillStop.HTTPS_ONLY -> BrowserNotice.HttpsOnly
            FillStop.NO_DETAILS -> BrowserNotice.NoDetails
            FillStop.NO_FIELDS -> BrowserNotice.NoFields
            FillStop.TOO_LARGE -> BrowserNotice.TooLarge
            FillStop.PAGE_CHANGED -> BrowserNotice.PageChanged
        }
    }

    /** The page moved on: a preview made for the old page is dropped. */
    fun pageChanged() {
        if (fill.value is FillUi.Preview) fill.value = FillUi.Idle
        external.value = null
    }

    // --- History (PARITY K14) ---

    fun deleteHistory(id: Long) = launchSafely { services.history.delete(id) }

    /** Rows here; the screen clears the WebView's own data ([clearWebData]). */
    fun clearHistory() = launchSafely {
        services.history.clear()
        notice.value = BrowserNotice.HistoryCleared
    }

    fun retryHistory() { reload.value++ }

    private fun <T> check(outcome: Outcome<T>): Boolean {
        if (outcome is Outcome.Failed) {
            notice.value = if (outcome.reason == Failure.NOT_FOUND) BrowserNotice.NoApp else BrowserNotice.Problem(outcome.reason)
        }
        return outcome is Outcome.Ok
    }

    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice.value = BrowserNotice.Problem(Failure.STORAGE)
            }
        }
    }

    private companion object {
        const val LAST_URL = "browser.lastUrl"
        const val SHOW_HISTORY = "browser.showHistory"
    }
}
