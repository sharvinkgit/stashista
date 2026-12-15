package com.stashista.core.model

import kotlinx.coroutines.flow.Flow

data class MyProfile(val id: Long, val name: String, val about: String, val photoFile: String?, val linkCount: Int)

data class SavedProfile(
    val id: Long,
    val title: String,
    val ownerName: String,
    val sharedOn: String,
    val photoFile: String?,
    val linkCount: Int,
)

interface ProfileRepository {
    fun observeMine(): Flow<List<MyProfile>>
    suspend fun create(name: String, about: String, photoFile: String?): Outcome<Long> // 4th = PROFILE_LIMIT
    suspend fun update(id: Long, name: String, about: String, photoFile: String?): Outcome<Unit>
    suspend fun delete(id: Long) // links stay in the library
    suspend fun addLinks(id: Long, linkIds: Collection<Long>)
    suspend fun removeLinks(id: Long, linkIds: Collection<Long>)
    fun observeSaved(): Flow<List<SavedProfile>>
    // one transaction; same title = date added, then "(2)", "(3)"
    suspend fun saveSnapshot(staged: StagedImport): Outcome<SavedProfile>
    suspend fun deleteSaved(id: Long)
}
