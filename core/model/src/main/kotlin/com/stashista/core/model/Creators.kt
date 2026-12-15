package com.stashista.core.model

import kotlinx.coroutines.flow.Flow

data class Creator(
    val id: String, // "platform:handle", lower case
    val platform: String,
    val handle: String,
    val displayName: String? = null,
    val profileUrl: String,
    val avatarUrl: String? = null,
    val followers: Long? = null,
    val bioLinks: List<String> = emptyList(),
    val personId: Long? = null, // same number = joined as one person
    val updatedAt: Long = 0,
)

enum class MatchStrength { STRONG, NAME } // STRONG: one public profile links to the other

data class CreatorMatch(val a: Creator, val b: Creator, val strength: MatchStrength)

enum class SiteKind { SHOP, POPULAR }

data class CreatorSite(
    val id: Long,
    val creatorId: String,
    val url: String,
    val domain: String,
    val kind: SiteKind,
    val addedByUser: Boolean,
)

interface CreatorRepository {
    fun observeAll(): Flow<List<Creator>>
    fun observeSavedCounts(): Flow<Map<String, Int>> // creator ID to number of links
    suspend fun get(id: String): Creator?
    suspend fun upsert(creator: Creator) // unknown never replaces a known value
    suspend fun needingRefresh(olderThan: Long, limit: Int): List<Creator>
    fun observeOpenMatches(): Flow<List<CreatorMatch>> // not answered yet
    suspend fun suggestMatch(a: String, b: String, strength: MatchStrength) // ignored after any answer
    suspend fun answerMatch(a: String, b: String, same: Boolean) // "No" is remembered
    suspend fun join(a: String, b: String)
    suspend fun separate(id: String) // also remembered as "No" for the others
    fun observeSites(creatorIds: Set<String>): Flow<List<CreatorSite>>
    suspend fun putSites(creatorId: String, sites: List<CreatorSite>)
    suspend fun deleteSite(id: Long)
}

interface CreatorService {
    fun refreshSoon(creatorIds: Collection<String>? = null) // throttled, background, no AI
    suspend fun addSite(creatorId: String, url: String): Outcome<Unit> // checked; adult or unclear = SITE_BLOCKED
    // temporary file for PhotoSanitizer; often SITE_BLOCKED
    suspend fun fetchProfilePhoto(profileUrl: String): Outcome<String>
}
