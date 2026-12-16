package com.stashista.core.model

import kotlinx.coroutines.flow.Flow

data class MyProfile(
    val id: Long,
    val name: String,
    val about: String,
    val photoFile: String?,
    val linkCount: Int,
    val shareId: String = "", // 32 lower-case hex, from my_profiles.share_id
)

data class SavedProfile(
    val id: Long,
    val title: String,
    val ownerName: String,
    val sharedOn: String,
    val photoFile: String?,
    val linkCount: Int,
    val shareId: String = "",
    val library: Boolean = false,
    val name: String? = null,
    val about: String? = null,
)

interface ProfileRepository {
    fun observeMine(): Flow<List<MyProfile>>
    suspend fun create(name: String, about: String, photoFile: String?): Outcome<Long> // 4th = PROFILE_LIMIT
    suspend fun update(id: Long, name: String, about: String, photoFile: String?): Outcome<Unit>
    suspend fun delete(id: Long) // links stay in the library
    suspend fun addLinks(id: Long, linkIds: Collection<Long>)
    suspend fun removeLinks(id: Long, linkIds: Collection<Long>)
    fun observeSaved(): Flow<List<SavedProfile>>
    /**
     * One transaction. Title: "<owner> <name>" for a profile, "<owner> library" for a library; if taken
     * "<base> <date>", then "<base> <date> (2)", "(3)" …
     */
    suspend fun saveSnapshot(staged: StagedImport): Outcome<SavedProfile>
    suspend fun deleteSaved(id: Long)
    suspend fun mine(id: Long): MyProfile?
    suspend fun saved(id: Long): SavedProfile?
    /** IDs of library links in profile [id], newest first. */
    suspend fun linkIds(id: Long): List<Long>
    /** Sets the photo of a saved profile after it was cleaned. */
    suspend fun setSavedPhoto(id: Long, photoFile: String?)
}
