package com.stashista.app

import android.graphics.Color
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val container get() = (application as StashistaApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        val services = container.services
        // Keeps the splash screen until settings are read, so the theme does not flash.
        installSplashScreen().setKeepOnScreenCondition { services.settings.settings.value == null }
        super.onCreate(savedInstanceState)
        // Transparent bars with the phone's default look; StashistaApp redoes this when the in-app dark mode differs.
        enableEdgeToEdge(SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT), SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT))
        // A recreation (rotation, process restore) must not save the same share again.
        if (savedInstanceState == null) handle(intent)
        setContent {
            val settings by services.settings.settings.collectAsStateWithLifecycle()
            settings?.let { StashistaApp(services, it, container.imageLoader) { opener -> container.browserOpener = opener } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** A link shared or opened from another app is untrusted: the parser checks it, the pipeline queues it. */
    private fun handle(received: Intent?) {
        val message = when (val incoming = IncomingIntentParser.parse(received)) {
            Incoming.Ignore -> return
            Incoming.NoLink -> R.string.incoming_no_link
            is Incoming.SaveUrl -> {
                lifecycleScope.launch {
                    val result = container.services.pipeline.submit(SaveRequest(incoming.url, incoming.source, incoming.title))
                    Toast.makeText(applicationContext, text(result), Toast.LENGTH_SHORT).show()
                }
                setIntent(Intent()) // a later recreation must not see the old share again
                return
            }
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        setIntent(Intent())
    }

    private fun text(result: SaveResult): String = when (result) {
        SaveResult.Queued -> getString(R.string.incoming_saving)
        is SaveResult.AlreadySaved -> getString(R.string.incoming_already_saved, result.title)
        SaveResult.AlreadyWaiting -> getString(R.string.incoming_already_waiting)
        SaveResult.NotALink -> getString(R.string.incoming_no_link)
        is SaveResult.Failed -> getString(R.string.incoming_failed)
    }
}
