package com.stashista.feature.home

import com.stashista.core.model.LinkSort
import com.stashista.core.model.SelectionState
import com.stashista.core.ui.LinkAction

/** Does nothing; for tests that only look at a state. */
internal object SilentActions : HomeActions {
    override fun setQuery(text: String) = Unit
    override fun setSort(sort: LinkSort) = Unit
    override fun select(key: String) = Unit
    override fun retry() = Unit
    override fun sync() = Unit
    override fun noticeShown() = Unit
    override fun add(url: String, title: String?) = Unit
    override fun startSelecting() = Unit
    override fun setSelection(selection: SelectionState) = Unit
    override fun stopSelecting() = Unit
    override fun perform(action: LinkAction, ids: Set<Long>) = Unit
    override fun editTitle(id: Long, title: String) = Unit
    override fun move(ids: Set<Long>, path: String) = Unit
    override fun addToFolders(ids: Set<Long>, paths: Set<String>) = Unit
    override fun problemShown() = Unit
    override fun createFolder(path: String) = Unit
}
