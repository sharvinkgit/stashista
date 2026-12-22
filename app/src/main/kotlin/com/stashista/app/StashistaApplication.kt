package com.stashista.app

import android.app.Application
import android.content.pm.ApplicationInfo
import android.os.StrictMode
import com.stashista.core.model.SafeLog

class StashistaApplication : Application() {
    lateinit var container: AppContainer
        private set

    /** The saved data is newer than this app: there is no [container], only the screen that says to update. */
    var newerData = false
        private set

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
        if (!newerData) container = AppContainer(this)
    }
}
