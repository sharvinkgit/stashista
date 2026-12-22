package com.stashista.core.ui.shelf

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.SavedStateHandle
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.ShelfFilter

/*
 * What `:app` asks a list page that is already there to do. It waits in the page's back stack entry until the page has
 * done it, so a page brought back with its old state still hears it.
 */

private const val OPEN = "shelf.open"
private const val TOP = "shelf.top"

/** `AppNavigator.openShelf`: a null [filter] leaves the list as the user left it; [glowId] is a new item to ring. */
class ShelfRequest(val shelf: Shelf, val filter: ShelfFilter?, val glowId: Long?)

fun SavedStateHandle.askShelf(request: ShelfRequest) {
    this[OPEN] = hashMapOf<String, Any?>(
        "shelf" to request.shelf.name,
        "filter" to request.filter?.let(::encode),
        "glow" to request.glowId,
    )
}

/** The open tab was tapped again. */
fun SavedStateHandle.askTop() {
    this[TOP] = true
}

/** Does what was asked of this page, once. */
@Composable
fun ShelfRequests(requests: SavedStateHandle?, onTop: suspend () -> Unit, onOpen: (ShelfRequest) -> Unit) {
    if (requests == null) return
    val open = remember(requests) { requests.getStateFlow<HashMap<String, Any?>?>(OPEN, null) }.collectAsState().value
    val top = remember(requests) { requests.getStateFlow(TOP, false) }.collectAsState().value
    val doOpen by rememberUpdatedState(onOpen)
    val doTop by rememberUpdatedState(onTop)
    LaunchedEffect(open) {
        val asked = open ?: return@LaunchedEffect
        val shelf = Shelf.entries.find { it.name == asked["shelf"] }
        @Suppress("UNCHECKED_CAST")
        val filter = (asked["filter"] as? Map<String, Any?>)?.let(::decode)
        requests[OPEN] = null
        if (shelf != null) doOpen(ShelfRequest(shelf, filter, asked["glow"] as? Long))
    }
    LaunchedEffect(top) {
        if (!top) return@LaunchedEffect
        doTop()
        requests[TOP] = false // last: clearing it first would cancel the scroll
    }
}
