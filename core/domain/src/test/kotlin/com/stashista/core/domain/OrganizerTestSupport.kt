package com.stashista.core.domain

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.fake.FakeFolderRepository
import com.stashista.core.model.fake.FakeLinkRepository
import com.stashista.core.model.fake.fakeLink

/** Links and folders in memory, with a clock that moves on. */
internal class SortEnv {
    var time = 10_000L
    val now: () -> Long = { ++time }
    val links = FakeLinkRepository(now = now)
    val folders = FakeFolderRepository(links, now)

    suspend fun add(
        url: String,
        title: String = url,
        folder: String = "Websites",
        category: LinkCategory = LinkCategory.WEBSITE,
        change: (LinkItem) -> LinkItem = { it },
    ): Long = links.save(change(fakeLink(url, title, folder, category))).id

    suspend fun row(id: Long) = checkNotNull(links.get(id))

    fun tags(link: LinkItem) = link.tags.map { it.folderPath }
}
