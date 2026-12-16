package com.stashista.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

enum class RangeSource { LOCAL, SHOPIFY, WOOCOMMERCE, JSONLD, AI }

data class SitePriceRange(
    val domain: String,
    val min: Double,
    val max: Double,
    val currency: String?,
    val source: RangeSource,
    val approximate: Boolean,
    val updatedAt: Long,
)

interface SitePriceRepository {
    fun observeAll(): Flow<Map<String, SitePriceRange>> // key: domain without www.
    suspend fun put(range: SitePriceRange)
    suspend fun isDue(domain: String, now: Long): Boolean
    suspend fun recordFailure(domain: String, now: Long) // wait 1, 2, 4, then 7 days
    /**
     * One transaction: true and records [now] as site_checks.ai_checked_at when [domain] was not AI-checked in the last
     * 30 days and fewer than [dailyLimit] domains have ai_checked_at >= [dayStart]. Counted before sending, like tryUseRequest.
     */
    suspend fun tryReserveAiCheck(domain: String, now: Long, dayStart: Long, dailyLimit: Int = 10): Boolean
}

data class RefreshState(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val updated: Int = 0)

interface PriceService {
    val state: StateFlow<RefreshState>
    // null = all products without a price; false = already running
    fun refresh(linkIds: Collection<Long>? = null): Boolean
    fun refreshShopRangesSoon(domains: Collection<String>) // background, no AI
}
