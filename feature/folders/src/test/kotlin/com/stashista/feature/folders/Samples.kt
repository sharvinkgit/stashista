package com.stashista.feature.folders

import com.stashista.core.model.Creator
import com.stashista.core.model.FolderSource
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderSources
import com.stashista.core.model.FolderTree
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.SourceInfo
import kotlinx.coroutines.flow.flowOf

internal fun link(
    id: Long,
    title: String = "Link $id",
    folder: String = "Websites",
    category: LinkCategory = LinkCategory.WEBSITE,
    domain: String = "example.com",
    creatorId: String? = null,
    key: String = "k$id",
) = LinkItem(
    id = id, url = "https://$domain/p/$key", canonicalKey = key, title = title, domain = domain, category = category,
    folderPath = folder, creatorId = creatorId, createdAt = id, updatedAt = id,
)

internal fun creator(
    handle: String,
    platform: String = "Instagram",
    name: String? = null,
    followers: Long? = null,
    avatar: String? = "https://img.example/$handle.jpg",
    updatedAt: Long = System.currentTimeMillis(),
) = Creator(
    id = "${platform.lowercase()}:${handle.lowercase()}", platform = platform, handle = handle, displayName = name,
    profileUrl = "https://${platform.lowercase()}.com/$handle", avatarUrl = avatar, followers = followers, updatedAt = updatedAt,
)

/** A library whose tree is fixed, so a test can have "Users" folders with creators (the in-memory fake has none). */
internal class FixedTreeSources(tree: FolderTree) : FolderSources {
    private val source = object : FolderSource {
        override val ref = FolderSourceRef.Library
        override val abilities = SourceAbility.entries.toSet() - SourceAbility.REMOVE_FROM_PROFILE - SourceAbility.COPY_OUT
        override fun observeInfo() = flowOf<SourceInfo?>(SourceInfo("Library", null, null, null))
        override fun observeTree() = flowOf(tree)
        override fun observeLinks(path: String?) = flowOf(emptyList<LinkItem>())
    }

    override fun open(ref: FolderSourceRef): FolderSource = source
}
