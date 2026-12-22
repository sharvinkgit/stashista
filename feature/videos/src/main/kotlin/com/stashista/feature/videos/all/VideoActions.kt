package com.stashista.feature.videos.all

import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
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

/** Opening a video marks it as watched. Returns why it could not be opened, else null. */
internal fun openVideo(services: AppServices, link: LinkItem): Failure? {
    val outcome = services.opener.openItem(link)
    if (outcome is Outcome.Failed) return outcome.reason
    write { services.links.setSeen(listOf(link.id), System.currentTimeMillis()) }
    return null
}

internal fun toggleFavourite(services: AppServices, link: LinkItem) {
    write { services.links.setFavourite(listOf(link.id), !link.favourite) }
}
