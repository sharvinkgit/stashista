package com.stashista.app

import android.util.Log
import com.stashista.core.model.SafeLog

/** The only place that writes to the phone log (SECURITY_PLAN 6.3). Set for debug builds only; release logs nothing. */
object AndroidLogSink : SafeLog.Sink {
    override fun write(level: SafeLog.Level, tag: String, message: String, errorClass: String?) {
        val text = if (errorClass == null) message else "$message ($errorClass)"
        when (level) {
            SafeLog.Level.DEBUG -> Log.d(tag, text)
            SafeLog.Level.INFO -> Log.i(tag, text)
            SafeLog.Level.WARN -> Log.w(tag, text)
            SafeLog.Level.ERROR -> Log.e(tag, text)
        }
    }
}
