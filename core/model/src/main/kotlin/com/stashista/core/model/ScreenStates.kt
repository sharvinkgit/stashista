package com.stashista.core.model

/** Held next to the state of every list: Home, Products, Websites, folder, creator. */
data class SelectionState(val selectedIds: Set<Long> = emptySet())

enum class LinkSort { NEWEST, OLDEST, TITLE, DOMAIN, PRICE_LOW, PRICE_HIGH }

data class RangeFilter(val scale: StepRange, val currency: String? = null, val currencies: List<String> = emptyList())

enum class CreatorSort { FOLLOWERS, SAVED, NAME }

data class CartState(
    val items: Load<List<LinkItem>> = Load.Loading,
    val pricedCount: Int = 0,
    val total: String? = null,
    val mixedCurrencies: Boolean = false,
)

data class AiSettingsState(
    val settings: AppSettings = AppSettings(),
    val keys: List<AiKeyInfo> = emptyList(),
    val usedToday: Int = 0,
    val models: ModelList? = null,
    val modelsOpen: Boolean = false,
    val testingKey: Long? = null,
    val testResult: KeyTest? = null,
)
