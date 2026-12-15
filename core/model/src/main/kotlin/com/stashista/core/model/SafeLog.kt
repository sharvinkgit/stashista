package com.stashista.core.model

/**
 * The only way to write to the phone log (SECURITY_PLAN 6.3). Give it fixed text; an error passes on its class name
 * only, because exception text can hold hosts, addresses or keys (OkHttp errors do). As a second line of defence, words
 * that look like an address, host, mail address, key or long number are replaced before the sink sees them.
 *
 * Writes nothing until [sink] is set. `:app` sets an Android `Log` sink; a build check (`checkUnsafeCalls`) bans
 * `android.util.Log`, `println` and `printStackTrace` everywhere else.
 */
object SafeLog {

    enum class Level { DEBUG, INFO, WARN, ERROR }

    fun interface Sink {
        fun write(level: Level, tag: String, message: String, errorClass: String?)

        companion object {
            val NONE = Sink { _, _, _, _ -> }
        }
    }

    const val MAX_MESSAGE = 200
    private const val MAX_TAG = 23 // Android's old tag limit
    private const val REMOVED = "[removed]"

    /** Looks like an address, host, mail address, parameter or a long number. */
    private val SUSPECT = Regex("""[/@\\=?&%#]|[\p{L}\p{N}][.:][\p{L}\p{N}]|\d{6,}""")

    @Volatile
    var sink: Sink = Sink.NONE

    fun d(tag: String, message: String, error: Throwable? = null) = log(Level.DEBUG, tag, message, error)
    fun i(tag: String, message: String, error: Throwable? = null) = log(Level.INFO, tag, message, error)
    fun w(tag: String, message: String, error: Throwable? = null) = log(Level.WARN, tag, message, error)
    fun e(tag: String, message: String, error: Throwable? = null) = log(Level.ERROR, tag, message, error)

    fun log(level: Level, tag: String, message: String, error: Throwable? = null) {
        val target = sink
        if (target === Sink.NONE) return
        try {
            target.write(level, scrub(tag, MAX_TAG), scrub(message, MAX_MESSAGE), error?.javaClass?.name)
        } catch (e: Exception) {
            // A broken sink must not break the caller, and there is nowhere safe left to report it.
        }
    }

    private fun scrub(text: String, max: Int): String =
        TextSafety.clean(text, max).split(' ').joinToString(" ") { word ->
            val secretLike = word.length >= 12 && word.any { it.isDigit() } && word.any { it.isLetter() }
            if (secretLike || word.length > 40 || SUSPECT.containsMatchIn(word)) REMOVED else word
        }
}
