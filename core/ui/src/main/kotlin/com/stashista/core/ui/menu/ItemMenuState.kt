package com.stashista.core.ui.menu

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.LinkItem
import com.stashista.core.model.SelectionState
import com.stashista.core.ui.shell.ToastMessage
import com.stashista.core.ui.toggle

/**
 * What a list shares with [ItemMenuHost] and [ItemSelectionBar]: which item's sheet is open, what is ticked and the
 * message to show. Make it with [rememberItemMenuState] and keep one per list.
 */
@Stable
class ItemMenuState internal constructor(val source: FolderSourceRef, ticked: Set<Long> = emptySet()) {
    /** Ticked items. While it is not empty (`selection.active`), a tap on a card calls [select]. */
    var selection by mutableStateOf(SelectionState(ticked))
        private set

    private var picking by mutableStateOf(false)

    /** The selection bar is up: something is ticked, or a "Select" button asked for it. */
    val selecting: Boolean get() = picking || selection.selectedIds.isNotEmpty()

    fun startSelecting() {
        picking = true
    }

    /** The screen shows it: `ToastHost(menu.toast, menu::toastDone, Modifier.align(Alignment.BottomCenter))`. */
    var toast by mutableStateOf<ToastMessage?>(null)
        internal set

    /** Set by [ItemMenuHost]. */
    internal var viewCart: () -> Unit = {}

    internal var menu by mutableStateOf<OpenMenu?>(null)
    internal var ask by mutableStateOf<Ask?>(null)

    /** Three dots or press and hold. [tag] is the folder path the item is listed under, when that is only a tag. */
    fun open(link: LinkItem, tag: String? = null) {
        menu = OpenMenu(link, tag)
    }

    /** Ticks or unticks one item; the first tick starts selecting. */
    fun select(id: Long) {
        selection = selection.toggle(id)
    }

    fun selectAll(ids: Collection<Long>) {
        selection = SelectionState(ids.toSet())
    }

    fun clearSelection() {
        picking = false
        selection = SelectionState()
    }

    fun toastDone() {
        toast = null
    }
}

internal data class OpenMenu(val link: LinkItem, val tag: String?)

/** A question or a sheet that is open over the list. */
internal sealed interface Ask {
    data class Remove(val links: List<LinkItem>) : Ask
    data class Folders(val links: List<LinkItem>, val multi: Boolean) : Ask
    data class Share(val link: LinkItem) : Ask
    data class Collection(val ids: Set<Long>) : Ask
}

@Composable
fun rememberItemMenuState(source: FolderSourceRef = FolderSourceRef.Library): ItemMenuState = rememberSaveable(
    source,
    saver = listSaver({ it.selection.selectedIds.toList() }, { ItemMenuState(source, it.toSet()) }),
) { ItemMenuState(source) }
