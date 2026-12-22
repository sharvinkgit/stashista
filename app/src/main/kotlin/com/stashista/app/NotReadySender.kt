package com.stashista.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.stashista.core.model.Outcome
import com.stashista.core.model.ShareSender
import com.stashista.core.model.ShareTarget

/**
 * shortcut: nothing is sent before T6-12 brings the real sender; every button that would send says so. It answers "Ok",
 * so that no screen adds a second, wrong message such as "no app can share this".
 */
class NotReadySender(private val context: Context) : ShareSender {
    override val hasWhatsApp = false

    override fun sendText(text: String, subject: String?, target: ShareTarget) = say()

    override fun sendFile(contentUri: String, target: ShareTarget) = say()

    private fun say(): Outcome<Unit> {
        Handler(Looper.getMainLooper()).post { Toast.makeText(context, R.string.sending_not_ready, Toast.LENGTH_LONG).show() }
        return Outcome.Ok(Unit)
    }
}
