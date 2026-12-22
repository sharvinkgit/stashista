package com.stashista.app

import android.os.Build
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.lifecycleScope
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaLogo
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppSettings
import com.stashista.core.ui.SecureFlag
import com.stashista.core.ui.rememberPhoneCheck
import com.stashista.core.ui.shell.PrimaryButton
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.stashista.core.ui.R as UiR

/**
 * Whether the app is open (SECURITY_PLAN 6.2). One per process and never stored, so a new process always starts locked. A screen
 * gate, not encryption. Main thread only. [now] counts from the start of the phone, so changing the clock does nothing.
 */
class AppLock(private val now: () -> Long = SystemClock::elapsedRealtime, private val turnOff: () -> Unit) {
    var open by mutableStateOf(false)
        private set
    private var leftAt: Long? = null
    private var closing = false
    private val held = ArrayList<() -> Unit>()

    /** The check was passed, or the lock is off. */
    fun passed() {
        open = true
        leftAt = null
        shown()
    }

    fun left() {
        leftAt = now()
    }

    fun returned() {
        val at = leftAt ?: return
        leftAt = null
        if (!open || now() - at < STAYS_OPEN_MS) return
        open = false
        closing = true
        Snapshot.sendApplyNotifications() // now, not a frame later: the first picture on the screen is the locked one
    }

    /**
     * [answer] hands a picked file or photo to the page that asked for it. While the app is just closing, that page is about to go and
     * would lose it half-way; a moment later Android keeps the answer and gives it to the page when it comes back.
     */
    fun deliver(answer: () -> Unit) {
        if (closing) held += answer else answer()
    }

    /** The pages are gone behind the lock, or open. */
    fun shown() {
        closing = false
        held.toList().also { held.clear() }.forEach { it() }
    }

    /** The phone's own lock was removed: open, and switch app lock off. Nobody is ever locked out of their own things. */
    fun screenLockGone() {
        passed()
        turnOff()
    }

    companion object {
        /** Long enough to pick a file or look at a video in its own app. */
        const val STAYS_OPEN_MS = 60_000L
    }
}

/** While locked, [content] is not composed at all, so nothing can read it; what it had open comes back afterwards. */
@Composable
internal fun AppLockGate(lock: AppLock, on: Boolean, waiting: Boolean, content: @Composable () -> Unit) {
    if (!on) SideEffect(lock::passed)
    val kept = rememberSaveableStateHolder()
    if (on && !lock.open) LockScreen(lock, waiting) else kept.SaveableStateProvider("app", content)
}

/** Asks by itself each time it comes up, but not again right after the person cancelled. [waiting]: another app sent something. */
@Composable
private fun LockScreen(lock: AppLock, waiting: Boolean) {
    SideEffect(lock::shown)
    val app = stringResource(UiR.string.app_name)
    val title = stringResource(R.string.lock_title, app)
    val check = rememberPhoneCheck(stringResource(R.string.lock_ask, app), lock::passed)
    var asking by rememberSaveable { mutableStateOf(false) }
    val ask = { if (check()) asking = true else lock.screenLockGone() }
    LifecycleResumeEffect(Unit) {
        if (asking) asking = false else ask() // asking: back from the system's screen
        onPauseOrDispose {}
    }
    val colors = StashistaTheme.colors
    Column(
        Modifier.fillMaxSize().background(colors.background).semantics { paneTitle = title }
            .safeDrawingPadding().verticalScroll(rememberScrollState()).padding(Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.m, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StashistaLogo(Modifier.size(64.dp))
        Text(
            title, Modifier.semantics { heading() },
            color = colors.text, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
        )
        if (waiting) {
            Text(stringResource(R.string.lock_waiting), color = colors.text2, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        }
        PrimaryButton(stringResource(R.string.lock_open), { ask() }, Modifier.widthIn(max = Sizes.sheetMaxWidth).fillMaxWidth())
    }
}

/** "Hide in recent apps". App lock does it too: the picture there would show what the lock hides. */
internal fun ComponentActivity.hideInRecents(settings: StateFlow<AppSettings?>) {
    lifecycleScope.launch {
        settings.filterNotNull().map { it.hideInRecents || it.appLock }.distinctUntilChanged().collectLatest { hide ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                setRecentsScreenshotEnabled(!hide)
            } else if (hide) {
                SecureFlag.acquire(window) // dialogs and sheets take it over from their window
                try {
                    awaitCancellation()
                } finally {
                    SecureFlag.release(window)
                }
            }
        }
    }
}
