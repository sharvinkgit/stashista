// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.app

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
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
import com.stashista.core.model.SaveSource
import com.stashista.core.ui.AppLanguage
import com.stashista.core.ui.shell.ToastMessage
import com.stashista.feature.profiles.ImportFileRoute
import com.stashista.feature.profiles.ImportLinkRoute
import com.stashista.feature.you.needsFirstStart
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app get() = application as StashistaApplication
    private val container get() = app.container

    /** Null until known; the splash screen stays up meanwhile, so the tabs never flash past. */
    private var firstStart by mutableStateOf<Boolean?>(null)

    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppLanguage.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Transparent bars with the phone's default look; StashistaApp redoes this when the in-app dark mode differs.
        enableEdgeToEdge(SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT), SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT))
        if (app.newerData) {
            setContent { StashistaTheme { DatabaseTooNewScreen() } }
            return
        }
        container.start()
        val services = container.services
        hideInRecents(services.settings.settings)
        // Keeps the splash screen until settings are read, so the theme does not flash.
        splash.setKeepOnScreenCondition { services.settings.settings.value == null || firstStart == null }
        lifecycleScope.launch { firstStart = needsFirstStart(applicationContext, services) }
        // The saved setting follows the choice, also one made on the phone's own language page.
        lifecycleScope.launch {
            val language = AppLanguage.chosen(this@MainActivity)
            if (services.settings.settings.filterNotNull().first().language != language) services.settings.update { it.copy(language = language) }
        }
        // A recreation (rotation, process restore) must not save the same share again.
        if (savedInstanceState == null) handle(intent)
        setContent {
            val settings by services.settings.settings.collectAsStateWithLifecycle()
            val left by container.leftToErase.collectAsStateWithLifecycle()
            if (left.isNotEmpty()) {
                StashistaTheme { ShredUnfinishedScreen(services, left) { container.eraseSettled() } }
                return@setContent
            }
            settings?.let {
                StashistaApp(
                    services, it, container.imageLoader, firstStart, onFirstStartDone = { firstStart = false }, container.photosDir,
                    container.incoming, container.appLock,
                ) { opener -> container.browserOpener = opener }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // With the lock off the app stays open, so that switching it on does not lock at once.
        if (!app.newerData && container.services.settings.settings.value?.appLock != false) container.appLock.returned()
    }

    override fun onStop() {
        super.onStop()
        if (!app.newerData && !isChangingConfigurations) container.appLock.left()
    }

    @Deprecated("Android's own way to hand over results; the pages use launchers")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (app.newerData) super.onActivityResult(requestCode, resultCode, data)
        else container.appLock.deliver { super.onActivityResult(requestCode, resultCode, data) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!app.newerData) handle(intent)
    }

    /**
     * What another app opens here is untrusted: the parser checks it, then a link is queued and a file or one of our own links gets a
     * preview page. Shared links, pictures and PDFs go to [ShareCardActivity].
     */
    private fun handle(received: Intent?) {
        val box = container.incoming
        when (val incoming = IncomingIntentParser.parse(received)) {
            Incoming.Ignore, is Incoming.KeepFile -> return
            Incoming.NoLink -> box.toast = ToastMessage(getString(R.string.incoming_no_link))
            is Incoming.PreviewLink -> box.page = ImportLinkRoute(incoming.payload)
            is Incoming.PreviewFile -> box.page = ImportFileRoute(incoming.source)
            is Incoming.SaveUrl -> if (incoming.source == SaveSource.OPEN_WITH) box.openWith(incoming)
        }
        setIntent(Intent()) // a later recreation must not see it again
    }
}
