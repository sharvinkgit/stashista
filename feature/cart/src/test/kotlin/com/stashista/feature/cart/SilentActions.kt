package com.stashista.feature.cart

import com.stashista.core.model.SelectionState
import com.stashista.core.ui.LinkAction

/** Does nothing; for screenshots and tests that only look at a state. */
internal object SilentActions : CartActions, OrdersActions {
    override fun retry() = Unit
    override fun perform(action: LinkAction, ids: Set<Long>) = Unit
    override fun editTitle(id: Long, title: String) = Unit
    override fun move(ids: Set<Long>, path: String) = Unit
    override fun addToFolders(ids: Set<Long>, paths: Set<String>) = Unit
    override fun createFolder(path: String) = Unit
    override fun startSelecting() = Unit
    override fun setSelection(selection: SelectionState) = Unit
    override fun stopSelecting() = Unit
    override fun problemShown() = Unit
    override fun markOrdered(ids: Set<Long>) = Unit
    override fun openShop(url: String) = Unit
}
