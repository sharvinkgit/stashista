package com.stashista.core.model

enum class Failure {
    EMPTY_NAME, NAME_TOO_LONG, INVALID_NAME, INVALID_PARENT, TOO_DEEP, ALREADY_EXISTS, NOT_FOUND, INSIDE_ITSELF,
    PROFILE_LIMIT, INVALID_LINK, OFFLINE, TIMEOUT, SITE_BLOCKED, SECRET_BUSY, SECRET_LOST, STORAGE_FULL, STORAGE,
    TOO_LARGE, UNSUPPORTED, // photo too big / not JPEG, PNG or WebP
}

sealed interface Outcome<out T> {
    data class Ok<out T>(val value: T) : Outcome<T>
    data class Failed(val reason: Failure) : Outcome<Nothing>
}

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<out T>(val value: T) : Load<T> // "empty" is Ready with an empty list
    data class Failed(val reason: Failure) : Load<Nothing>
}
