package com.stashista.core.model

/** The name a user shares under (P4-03, P4-07). */
object Usernames {
    private val VALID = Regex("^[A-Za-z0-9._]{3,20}$")

    fun isValid(name: String): Boolean = VALID.matches(name)

    fun clean(raw: String): String = raw.trim()
}
