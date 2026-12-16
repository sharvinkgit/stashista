package com.stashista.core.model

import kotlinx.coroutines.flow.Flow

/** Who created a folder. (v1.2) */
enum class FolderOrigin {
    /** Seeded default tree (Social/..., Shopping/Products, Websites). Never auto-deleted. */
    DEFAULT,
    /** Created by the user. Never auto-deleted. */
    USER,
    /** Created automatically by rules/AI. Auto-deleted when it becomes empty. */
    AUTO;

    companion object {
        fun fromName(name: String?): FolderOrigin = entries.firstOrNull { it.name == name } ?: AUTO
    }
}

/** What to do with the contents of a folder being deleted. (v1.2) */
enum class FolderDeleteMode {
    /** Move links of the folder and all its subfolders to the deleted folder's parent
     *  (or to the category default root when it was a root folder). */
    MOVE_LINKS_TO_PARENT,
    /** Delete the folder, all subfolders and every link inside them. */
    DELETE_LINKS,
}

data class Folder(
    val id: Long,
    val path: String,
    val origin: FolderOrigin,
    val createdAt: Long,
) {
    val name: String get() = path.substringAfterLast('/')
    val parentPath: String? get() = path.substringBeforeLast('/', "").ifEmpty { null }
}

interface FolderRepository {
    fun observeAll(): Flow<List<Folder>> // ordered by path
    suspend fun paths(): List<String>
    suspend fun ensure(rawPath: String, origin: FolderOrigin = FolderOrigin.AUTO): String // stored spelling
    suspend fun create(parentPath: String?, name: String): Outcome<String>
    suspend fun rename(path: String, newName: String): Outcome<String> // existing name = merge
    suspend fun move(path: String, newParentPath: String?): Outcome<String> // new; same merge rule
    suspend fun delete(path: String, mode: FolderDeleteMode): Outcome<Unit>
    /** Numbers for the delete dialog: distinct links whose main folder is inside, and links only tagged there. */
    suspend fun deleteImpact(path: String): FolderDeleteImpact
}

data class FolderDeleteImpact(val subfolders: Int, val mainLinks: Int, val taggedOnlyLinks: Int)
