package com.stashista.app

import android.app.Application
import android.content.pm.ApplicationInfo
import android.os.StrictMode
import com.stashista.core.model.SafeLog

class StashistaApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            SafeLog.sink = AndroidLogSink
            // Disk or network on the main thread crashes a debug build, so it is found the day it is written (PLAN section 9).
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder().detectDiskReads().detectDiskWrites().detectNetwork().penaltyLog().penaltyDeath().build(),
            )
        }
        container = AppContainer(this)
    }
}
