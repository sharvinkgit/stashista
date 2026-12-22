package com.stashista.feature.videos.all

import com.stashista.core.model.AppServices
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Outcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Writes outlive the screen: opening a video leaves it at once. A failed write only leaves the old mark. */
private val writes = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

private fun write(block: suspend () -> Unit) {
    writes.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
}

/** Opening a video marks it as watched. */
internal fun openVideo(services: AppServices, link: LinkItem) {
    if (services.opener.openItem(link) is Outcome.Ok) write { services.links.setSeen(listOf(link.id), System.currentTimeMillis()) }
}

internal fun toggleFavourite(services: AppServices, link: LinkItem) {
    write { services.links.setFavourite(listOf(link.id), !link.favourite) }
}
