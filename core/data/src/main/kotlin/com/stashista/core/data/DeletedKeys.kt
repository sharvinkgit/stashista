package com.stashista.core.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Canonical keys of links that are gone, announced after the transaction committed. The link and folder repositories
 * share one, so a link deleted with its folder is forgotten at once too (PARITY B09).
 */
class DeletedKeys {
    private val sink = MutableSharedFlow<Set<String>>(extraBufferCapacity = 64)
    val flow: Flow<Set<String>> get() = sink

    internal fun announce(keys: Set<String>) {
        if (keys.isNotEmpty()) sink.tryEmit(keys)
    }
}
