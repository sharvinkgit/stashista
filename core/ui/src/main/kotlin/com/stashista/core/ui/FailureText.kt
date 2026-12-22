package com.stashista.core.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.stashista.core.model.Failure

/**
 * The only place a [Failure] becomes words (PLAN section 3), Regular wording: no blame, no exclamation mark, and
 * it says when the data is safe. Girly (P5-04) adds a second table for friendly cases only.
 */
@StringRes
fun failureRes(failure: Failure): Int = when (failure) {
    Failure.EMPTY_NAME -> R.string.failure_empty_name
    Failure.NAME_TOO_LONG -> R.string.failure_name_too_long
    Failure.INVALID_NAME -> R.string.failure_invalid_name
    Failure.INVALID_PARENT -> R.string.failure_invalid_parent
    Failure.TOO_DEEP -> R.string.failure_too_deep
    Failure.ALREADY_EXISTS -> R.string.failure_already_exists
    Failure.NOT_FOUND -> R.string.failure_not_found
    Failure.INSIDE_ITSELF -> R.string.failure_inside_itself
    Failure.PROFILE_LIMIT -> R.string.failure_profile_limit
    Failure.INVALID_LINK -> R.string.failure_invalid_link
    Failure.OFFLINE -> R.string.failure_offline
    Failure.TIMEOUT -> R.string.failure_timeout
    Failure.SITE_BLOCKED -> R.string.failure_site_blocked
    Failure.SECRET_BUSY -> R.string.failure_secret_busy
    Failure.SECRET_LOST -> R.string.failure_secret_lost
    Failure.STORAGE_FULL -> R.string.failure_storage_full
    Failure.STORAGE -> R.string.failure_storage
    Failure.TOO_LARGE -> R.string.failure_too_large
    Failure.UNSUPPORTED -> R.string.failure_unsupported
}

@Composable
fun failureText(failure: Failure): String = stringResource(failureRes(failure))
