package com.stashista.core.ui

import com.stashista.core.model.Failure

/**
 * The only place a [Failure] becomes words (PLAN section 3), Regular wording: no blame, no exclamation mark, and
 * it says when the data is safe. Girly (P5-04) adds a second table for friendly cases only.
 */
fun failureText(failure: Failure): String = when (failure) {
    Failure.EMPTY_NAME -> "Type a name first."
    Failure.NAME_TOO_LONG -> "That name is too long. Shorten it and try again."
    Failure.INVALID_NAME -> "That name cannot be used. Letters, numbers and spaces work."
    Failure.INVALID_PARENT -> "That folder cannot hold other folders."
    Failure.TOO_DEEP -> "Folders can go only a few levels deep."
    Failure.ALREADY_EXISTS -> "There is already one with that name."
    Failure.NOT_FOUND -> "That item is gone. Nothing else changed."
    Failure.INSIDE_ITSELF -> "A folder cannot go inside itself."
    Failure.PROFILE_LIMIT -> "You can have 3 collections. Delete one to make another."
    Failure.INVALID_LINK -> "That does not look like a web link."
    Failure.OFFLINE -> "You are offline. Links are saved now and filled in later."
    Failure.TIMEOUT -> "The site took too long to answer. Your links are safe."
    Failure.SITE_BLOCKED -> "This site cannot be opened from this app."
    Failure.SECRET_BUSY -> "The key store is busy. Try again in a moment."
    Failure.SECRET_LOST -> "A saved key could not be read. Add it again; your links are safe."
    Failure.STORAGE_FULL -> "The phone is out of space. Free some up, then try again. Your links are safe."
    Failure.STORAGE -> "Something went wrong reading your phone's storage. Your links are still there."
    Failure.TOO_LARGE -> "That photo is too big. Pick a smaller one."
    Failure.UNSUPPORTED -> "That photo type cannot be used. Pick a JPEG, PNG or WebP photo."
}
