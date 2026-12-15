package com.stashista.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val services = (application as StashistaApplication).container.services
        // Keeps the splash screen until settings are read, so the theme does not flash.
        installSplashScreen().setKeepOnScreenCondition { services.settings.settings.value == null }
        super.onCreate(savedInstanceState)
        // Transparent bars with the phone's default look; StashistaApp redoes this when the in-app dark mode differs.
        enableEdgeToEdge(SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT), SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT))
        setContent {
            val settings by services.settings.settings.collectAsStateWithLifecycle()
            settings?.let { StashistaApp(services, it) }
        }
    }
}
