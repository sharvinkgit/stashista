package com.stashista.feature.settings

import android.content.res.Resources
import com.stashista.core.model.AiJob
import com.stashista.core.model.AiKeyInfo
import com.stashista.core.model.AiStop
import com.stashista.core.model.KeyState
import com.stashista.core.model.KeyTest

/** The shortest key the app accepts. The repository refuses shorter ones too, so the last 4 characters never show a whole key. */
internal const val MIN_KEY_LENGTH = 12

/** Where a key can be created (v1.2 link in the key field, PARITY J16). */
internal const val KEY_PAGE_URL = "https://console.groq.com/keys"

/** The jobs that have their own model choice. TEST always uses the sort model. */
internal val modelJobs = listOf(AiJob.SORT, AiJob.PRICE)

internal enum class KeyProblem { EMPTY, HAS_SPACES, TOO_SHORT }

/** Null when [text] can be saved as a key (v1.2 messages: "Paste your API key first", "An API key can't contain spaces"). */
internal fun keyProblem(text: String): KeyProblem? {
    val key = text.trim()
    return when {
        key.isEmpty() -> KeyProblem.EMPTY
        key.any(Char::isWhitespace) -> KeyProblem.HAS_SPACES
        key.length < MIN_KEY_LENGTH -> KeyProblem.TOO_SHORT
        else -> null
    }
}

internal sealed interface KeyStatus {
    data object Working : KeyStatus
    data object NotWorking : KeyStatus
    data object Unreadable : KeyStatus
    data object Off : KeyStatus
    data class Resting(val until: Long) : KeyStatus
}

/** [now] is the clock of the moment of drawing, so a rest that has ended is not shown (PROGRESS P3-01 follow-up). */
internal fun keyStatus(key: AiKeyInfo, now: Long): KeyStatus = when {
    key.state == KeyState.UNREADABLE -> KeyStatus.Unreadable
    key.state == KeyState.NOT_WORKING -> KeyStatus.NotWorking
    !key.enabled -> KeyStatus.Off
    key.restingUntil != null && key.restingUntil!! > now -> KeyStatus.Resting(key.restingUntil!!)
    else -> KeyStatus.Working
}

/** The earliest end of a rest that is still running, to know when to draw again. */
internal fun nextRestEnd(keys: List<AiKeyInfo>, now: Long): Long? = keys.mapNotNull { it.restingUntil }.filter { it > now }.minOrNull()

/** "Automatic" (null) first, then the provider's models. A model chosen earlier that is no longer listed stays, so the choice is visible. */
internal fun modelChoices(models: List<String>, chosen: String?): List<String?> =
    listOf<String?>(null) + (models + listOfNotNull(chosen)).distinct()

/** The provider's reply is shown as plain text, at most 40 characters, one line, and with anything that looks like a key removed. */
internal fun cleanReply(reply: String): String =
    reply.replace(Regex("gsk_\\S*"), "\u2026").replace(Regex("\\s+"), " ").trim().take(40)

/** What the user reads after "Test" (v1.2 AiClient.kt:421-452, PARITY J15). [time] formats the end of a rest; [models] is the size of the saved model list. */
internal fun keyTestMessage(r: Resources, result: KeyTest, time: (Long) -> String, models: Int? = null): String = when (result) {
    is KeyTest.Works -> {
        val reply = cleanReply(result.reply)
        val head = if (reply.isEmpty()) r.getString(R.string.ai_test_works, result.model) else r.getString(R.string.ai_test_works_reply, result.model, reply)
        val note = result.unavailable?.let { head + " \u00b7 " + r.getString(R.string.ai_test_unavailable, cleanReply(it), result.model) } ?: head
        if (models != null && models > 0) note + " \u00b7 " + r.getQuantityString(R.plurals.ai_notice_models, models, models) else note
    }
    is KeyTest.Failed -> when (val stop = result.stop) {
        null -> r.getString(R.string.ai_test_rejected)
        AiStop.NoKey -> r.getString(R.string.ai_test_no_key)
        AiStop.SwitchedOff -> r.getString(R.string.ai_test_failed) // a key test ignores the AI switch; never "turn on AI mode"
        AiStop.DailyLimit -> r.getString(R.string.ai_test_daily_limit)
        is AiStop.Resting -> r.getString(R.string.ai_test_resting, time(stop.until))
        AiStop.Offline -> r.getString(R.string.ai_test_offline)
        AiStop.ProviderProblem -> r.getString(R.string.ai_test_provider)
    }
}
