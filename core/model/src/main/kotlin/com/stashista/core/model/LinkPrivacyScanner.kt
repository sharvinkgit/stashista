package com.stashista.core.model

import java.util.Locale

/**
 * Spots links that may be private before they are shared (SECURITY_PLAN 3.5, threat T4). Pure; never fetches.
 * Looks at query names, the fragment and the user-name part only: a secret in the path (a private document link)
 * cannot be seen. False alarms are fine; the user can tick the link again.
 */
object LinkPrivacyScanner {

    private val SECRET_WORDS = setOf(
        "token", "key", "apikey", "auth", "session", "sid", "code", "sig", "signature",
        "password", "otp", "invite", "jwt",
    )

    // Names whose parts alone are not secret words ("x", "amz", "credential").
    private val SECRET_NAMES = setOf("access_token", "api_key", "x-amz-signature", "x-amz-credential")

    private val NON_WORD = Regex("[^A-Za-z0-9]+")
    private val CAMEL = Regex("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])")

    /** SECRET_IN_URL, LOCAL_ADDRESS or null. */
    fun scan(url: String): PrivacyWarning? {
        val u = UrlUtils.parseHttpUrl(url) ?: return null
        val fragment = u.fragment.orEmpty()
        val names = u.queryParameterNames + fragment.split('&').map { it.substringBefore('=') }
        val texts = names + fragment + u.username
        return when {
            u.password.isNotEmpty() -> PrivacyWarning.SECRET_IN_URL // a password in the address is a secret by itself
            names.any { it.lowercase(Locale.ROOT) in SECRET_NAMES } -> PrivacyWarning.SECRET_IN_URL
            texts.any { text -> words(text).any { it in SECRET_WORDS } } -> PrivacyWarning.SECRET_IN_URL
            LocalAddresses.isLocal(u.host) -> PrivacyWarning.LOCAL_ADDRESS
            else -> null
        }
    }

    /** Removes trackers with the v1.2 list (UrlUtils' tracking rules), keeps YouTube v and t. [url] unchanged if it cannot parse. */
    fun cleanForSharing(url: String): String = UrlUtils.stripTrackers(url)

    private fun words(text: String): List<String> =
        text.split(NON_WORD).flatMap { it.split(CAMEL) }.filter { it.isNotEmpty() }.map { it.lowercase(Locale.ROOT) }
}
