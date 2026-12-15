package com.stashista.core.model

import kotlinx.coroutines.flow.Flow

sealed interface FolderSourceRef {
    data object Library : FolderSourceRef
    data class MyProfile(val id: Long) : FolderSourceRef
    data class SavedProfile(val id: Long) : FolderSourceRef
    data class ImportPreview(val token: String) : FolderSourceRef
}

enum class SourceAbility { EDIT_FOLDERS, EDIT_LINKS, ORGANIZE, REMOVE_FROM_PROFILE, COPY_OUT, SHARE, PICTURES_AT_ONCE }

data class SourceInfo(val title: String, val fromName: String?, val about: String?, val date: Long?)

data class FolderNode(
    val path: String,
    val origin: FolderOrigin,
    val directLinks: Int,
    val totalLinks: Int, // distinct links
    val creatorPlatform: String? = null,
    val creatorCount: Int = 0, // "Users" folders
)

data class FolderTree(val nodes: List<FolderNode>, val linkCount: Int)

interface FolderSource {
    val ref: FolderSourceRef
    val abilities: Set<SourceAbility>
    fun observeInfo(): Flow<SourceInfo?> // null = it was deleted: leave the screen
    fun observeTree(): Flow<FolderTree>
    fun observeLinks(path: String?): Flow<List<LinkItem>> // whole subtree; null = everything
}

interface FolderSources { fun open(ref: FolderSourceRef): FolderSource }
