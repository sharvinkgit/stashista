package com.stashista.core.ui

import com.stashista.core.model.SelectionState

val SelectionState.active: Boolean get() = selectedIds.isNotEmpty()

operator fun SelectionState.contains(id: Long): Boolean = id in selectedIds

fun SelectionState.toggle(id: Long): SelectionState =
    SelectionState(if (id in selectedIds) selectedIds - id else selectedIds + id)

/** Tap while selecting adds or removes the link; otherwise it opens. Long press always starts or extends. */
fun SelectionState.tap(id: Long, open: () -> Unit, change: (SelectionState) -> Unit) {
    if (active) change(toggle(id)) else open()
}
