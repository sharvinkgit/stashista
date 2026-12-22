package com.stashista.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.feature.settings.ShredUnfinishedScreen
import com.stashista.feature.you.needsFirstStart
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val app get() = application as StashistaApplication
    private val container get() = app.container

    /** Null until known; the splash screen stays up meanwhile, so the tabs never flash past. */
    private var firstStart by mutableStateOf<Boolean?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Transparent bars with the phone's default look; StashistaApp redoes this when the in-app dark mode differs.
        enableEdgeToEdge(SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT), SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT))
        if (app.newerData) {
            setContent { StashistaTheme { DatabaseTooNewScreen() } }
            return
        }
        val services = container.services
        // Keeps the splash screen until settings are read, so the theme does not flash.
        splash.setKeepOnScreenCondition { services.settings.settings.value == null || firstStart == null }
        lifecycleScope.launch { firstStart = needsFirstStart(applicationContext, services) }
        // A recreation (rotation, process restore) must not save the same share again.
        if (savedInstanceState == null) handle(intent)
        setContent {
            val settings by services.settings.settings.collectAsStateWithLifecycle()
            val left by container.leftToErase.collectAsStateWithLifecycle()
            if (left.isNotEmpty()) {
                StashistaTheme { ShredUnfinishedScreen(services, left) { container.leftToErase.value = emptySet() } }
                return@setContent
            }
            settings?.let {
                StashistaApp(
                    services, it, container.imageLoader, firstStart, onFirstStartDone = { firstStart = false }, container.photosDir,
                ) { opener -> container.browserOpener = opener }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!app.newerData) handle(intent)
    }

    /** A link shared or opened from another app is untrusted: the parser checks it, the pipeline queues it. */
    private fun handle(received: Intent?) {
        val message = when (val incoming = IncomingIntentParser.parse(received)) {
            Incoming.Ignore -> return
            Incoming.NoLink -> R.string.incoming_no_link
            is Incoming.SaveUrl -> {
                // The app scope, not lifecycleScope: a rotation or finish right after a share must not cancel the save.
                container.scope.launch {
                    val result = container.services.pipeline.submit(SaveRequest(incoming.url, incoming.source, incoming.title))
                    val shown = text(result)
                    withContext(Dispatchers.Main) { Toast.makeText(applicationContext, shown, Toast.LENGTH_SHORT).show() }
                }
                setIntent(Intent()) // a later recreation must not see the old share again
                return
            }
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        setIntent(Intent())
    }

    private fun text(result: SaveResult): String = when (result) {
        SaveResult.Queued, is SaveResult.Saved -> getString(R.string.incoming_saving)
        is SaveResult.AlreadySaved -> getString(R.string.incoming_already_saved, result.title)
        SaveResult.AlreadyWaiting -> getString(R.string.incoming_already_waiting)
        SaveResult.NotALink -> getString(R.string.incoming_no_link)
        is SaveResult.Failed -> getString(R.string.incoming_failed)
    }
}
