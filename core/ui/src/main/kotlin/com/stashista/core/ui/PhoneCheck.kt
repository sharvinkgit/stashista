package com.stashista.core.ui

import android.app.Activity
import android.app.KeyguardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * Asks for the phone's own fingerprint, face or PIN on the system's screen, then calls [onPassed]. The returned function starts it
 * and gives false when the phone has no screen lock, so there is nothing to ask for.
 */
@Composable
fun rememberPhoneCheck(title: String, onPassed: () -> Unit): () -> Boolean {
    val guard = LocalContext.current.getSystemService(KeyguardManager::class.java)
    val screen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) onPassed()
    }
    return {
        @Suppress("DEPRECATION") // the replacement needs a new library
        val ask = if (guard.isDeviceSecure) guard.createConfirmDeviceCredentialIntent(title, null) else null
        if (ask != null) screen.launch(ask)
        ask != null
    }
}
