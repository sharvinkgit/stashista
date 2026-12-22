package com.stashista.app

import com.stashista.core.ui.tagRes
import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Resources
import android.os.Build
import android.os.StrictMode
import com.stashista.core.model.SafeLog
import com.stashista.core.model.shelf.TagNames
import com.stashista.core.ui.AppLanguage

class StashistaApplication : Application() {
    lateinit var container: AppContainer
        private set

    /** The saved data is newer than this app: there is no [container], only the screen that says to update. */
    var newerData = false
        private set

    /** The language choice is read here, before the debug rules below forbid disk reads. */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        AppLanguage.wrap(base)
    }

    private var localized: Pair<String, Resources>? = null

    /** Below Android 13, words asked of the app itself (toasts, workers) follow the chosen language, also after a change. */
    override fun getResources(): Resources {
        val own = super.getResources()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return own
        val tag = AppLanguage.chosen(baseContext) ?: return own
        localized?.let { if (it.first == tag) return it.second }
        return AppLanguage.wrap(baseContext).resources.also { localized = tag to it }
    }

    override fun onCreate() {
        super.onCreate()
        newerData = madeByNewerVersion(this) // before the debug rules below: this one quick read is meant to be here
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            SafeLog.sink = AndroidLogSink
            // Disk or network on the main thread crashes a debug build, so it is found the day it is written (PLAN section 9).
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder().detectDiskReads().detectDiskWrites().detectNetwork().penaltyLog().penaltyDeath().build(),
            )
        }
        TagNames.shownAs = { name -> tagRes(name)?.let { resources.getString(it) } } // asked anew, so it follows the language
        if (!newerData) container = AppContainer(this)
    }
}
