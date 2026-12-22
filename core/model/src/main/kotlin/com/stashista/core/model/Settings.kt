package com.stashista.core.model

import com.stashista.core.model.shelf.ShelfSort
import kotlinx.coroutines.flow.StateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class ThemeStyle { REGULAR, GIRLY }

enum class GridDensity { COMFORTABLE, COMPACT }

/** [style], [paletteId], [accent] and [gridDensity] belong to the old look and go in T5-27. */
data class AppSettings(
    val username: String? = null,
    val photoFile: String? = null,
    val avatar: String? = null, // avatar = drawing recipe, JSON
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val style: ThemeStyle = ThemeStyle.REGULAR,
    val paletteId: String = "default",
    val accent: Int? = null,
    val textScale: Float = 1f,
    val gridDensity: GridDensity = GridDensity.COMFORTABLE,
    val reduceMotion: Boolean = false,
    val aiOn: Boolean = false,
    val aiAutoSort: Boolean = true,
    val aiSortReels: Boolean = true,
    val aiProvider: String = "groq",
    val aiDailyLimit: Int = 100,
    val aiModels: Map<AiJob, String> = emptyMap(), // no entry = automatic choice
    val openLinksInApps: Boolean = true,
    val appLock: Boolean = false,
    val hideInRecents: Boolean = false,
    val itemsPerRow: Int = 3,
    val startTab: MainTab = MainTab.HOME,
    val askBeforeRemoving: Boolean = true,
    val videoApps: Set<String> = emptySet(), // favourite apps, first among the source chips
    val videoSort: ShelfSort = ShelfSort.NEWEST,
    val language: String? = null, // language tag; null = same as the phone
    val aiCompanies: Set<String> = emptySet(), // AI companies the person said yes to by name
    val lastBackupAt: Long? = null, // last backup that was written and read back; not itself part of a backup
)

/**
 * May links be sent to these companies? Groq is what switching AI on agreed to (version 1.1.0); any other company
 * needs its own yes.
 */
fun AppSettings.mayUseAi(companies: Collection<String>): Boolean = companies.all { it == "Groq" || it in aiCompanies }

interface SettingsRepository {
    val settings: StateFlow<AppSettings?> // null until the first read; the splash screen waits for it
    suspend fun update(change: (AppSettings) -> AppSettings) // one transaction
}
