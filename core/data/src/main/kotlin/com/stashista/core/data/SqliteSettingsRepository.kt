package com.stashista.core.data

import android.database.sqlite.SQLiteDatabase
import com.stashista.core.model.AiJob
import com.stashista.core.model.AppSettings
import com.stashista.core.model.MainTab
import com.stashista.core.model.SettingsRepository
import com.stashista.core.model.ThemeMode
import com.stashista.core.model.shelf.ShelfSort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * [AppSettings] in the `settings` table, one row per field (PLAN section 5). A missing row, an unknown name or a bad value
 * gives the default of that field; a null field has no row. [scope] comes from the app container (no hidden scopes);
 * reads run on the IO pool, never on the main thread. After [update] returns, [settings] already holds the new value.
 * The settings of the old look (style, palette, accent, density) are not read or written; stored values are left alone.
 */
class SqliteSettingsRepository(private val db: StashistaDatabase, scope: CoroutineScope) : SettingsRepository {

    private val state = MutableStateFlow<AppSettings?>(null)
    override val settings: StateFlow<AppSettings?> = state.asStateFlow()
    private val updating = Mutex()

    // Follows every commit, also from other writers (import). update() sets the state itself, so it is never behind.
    private val follow = db.observe<AppSettings?>("settings") { decode(readRows(it)) }.onEach { state.value = it }.launchIn(scope)

    /** Reads, changes and writes in one transaction, so two updates at once both count. [change] must be quick and pure. */
    override suspend fun update(change: (AppSettings) -> AppSettings) = updating.withLock {
        // Under the lock, so a slower update can never put an older value back into [state] after a newer one.
        state.value = db.write("settings") { d ->
            val current = readRows(d)
            val next = encode(change(decode(current)))
            for (name in KNOWN) {
                val value = next[name]
                when {
                    value == null -> d.execSQL("DELETE FROM settings WHERE name = ?", arrayOf<Any>(name))
                    current[name] != value -> d.execSQL("INSERT OR REPLACE INTO settings(name, value) VALUES (?, ?)", arrayOf<Any>(name, value))
                }
            }
            decode(next)
        }
    }

    private fun readRows(d: SQLiteDatabase): Map<String, String> =
        d.rawQuery("SELECT name, value FROM settings", null).use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) } }

    private fun decode(r: Map<String, String>): AppSettings {
        val d = AppSettings()
        fun bool(name: String, default: Boolean) = when (r[name]) {
            "1" -> true
            "0" -> false
            else -> default
        }
        return AppSettings(
            username = r["username"]?.takeIf { it.isNotBlank() },
            photoFile = r["photo_file"]?.takeIf { it.isNotBlank() },
            avatar = r["avatar"]?.takeIf { it.isNotBlank() },
            themeMode = ThemeMode.entries.firstOrNull { it.name == r["theme_mode"] } ?: d.themeMode,
            textScale = r["text_scale"]?.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f } ?: d.textScale,
            reduceMotion = bool("reduce_motion", d.reduceMotion),
            aiOn = bool("ai_on", d.aiOn),
            aiAutoSort = bool("ai_auto_sort", d.aiAutoSort),
            aiSortReels = bool("ai_sort_reels", d.aiSortReels),
            aiProvider = r["ai_provider"]?.takeIf { it.isNotBlank() } ?: d.aiProvider,
            aiDailyLimit = r["ai_daily_limit"]?.toIntOrNull()?.takeIf { it >= 0 } ?: d.aiDailyLimit,
            aiModels = AiJob.entries.mapNotNull { job -> r[MODEL + job.name]?.takeIf { it.isNotBlank() }?.let { job to it } }.toMap(),
            openLinksInApps = bool("open_links_in_apps", d.openLinksInApps),
            appLock = bool("app_lock", d.appLock),
            hideInRecents = bool("hide_in_recents", d.hideInRecents),
            itemsPerRow = r["items_per_row"]?.toIntOrNull()?.takeIf { it in 1..6 } ?: d.itemsPerRow,
            startTab = MainTab.entries.firstOrNull { it.name == r["start_tab"] } ?: d.startTab,
            askBeforeRemoving = bool("ask_before_removing", d.askBeforeRemoving),
            videoApps = r["video_apps"]?.lines()?.filter { it.isNotBlank() }?.toSet() ?: d.videoApps,
            videoSort = ShelfSort.entries.firstOrNull { it.name == r["video_sort"] } ?: d.videoSort,
            language = r["language"]?.takeIf { it.isNotBlank() },
            aiCompanies = r["ai_companies"]?.lines()?.filter { it.isNotBlank() }?.toSet() ?: d.aiCompanies,
            lastBackupAt = r[LAST_BACKUP]?.toLongOrNull(),
        )
    }

    private fun encode(s: AppSettings): Map<String, String> = buildMap {
        fun bool(name: String, v: Boolean) = put(name, if (v) "1" else "0")
        s.username?.let { put("username", it) }
        s.photoFile?.let { put("photo_file", it) }
        s.avatar?.let { put("avatar", it) }
        put("theme_mode", s.themeMode.name)
        put("text_scale", s.textScale.toString())
        bool("reduce_motion", s.reduceMotion)
        bool("ai_on", s.aiOn)
        bool("ai_auto_sort", s.aiAutoSort)
        bool("ai_sort_reels", s.aiSortReels)
        put("ai_provider", s.aiProvider)
        put("ai_daily_limit", s.aiDailyLimit.toString())
        s.aiModels.forEach { (job, model) -> put(MODEL + job.name, model) }
        bool("open_links_in_apps", s.openLinksInApps)
        bool("app_lock", s.appLock)
        bool("hide_in_recents", s.hideInRecents)
        put("items_per_row", s.itemsPerRow.toString())
        put("start_tab", s.startTab.name)
        bool("ask_before_removing", s.askBeforeRemoving)
        put("video_apps", s.videoApps.joinToString("\n"))
        put("video_sort", s.videoSort.name)
        s.language?.let { put("language", it) }
        put("ai_companies", s.aiCompanies.joinToString("\n"))
        s.lastBackupAt?.let { put(LAST_BACKUP, it.toString()) }
    }

    internal companion object {
        const val MODEL = "ai_model."
        private const val LAST_BACKUP = "last_backup_at"
        val IN_BACKUP = listOf(
            "username", "photo_file", "avatar", "theme_mode", "text_scale",
            "reduce_motion", "ai_on", "ai_auto_sort", "ai_sort_reels", "ai_provider", "ai_daily_limit",
            "open_links_in_apps", "app_lock", "hide_in_recents",
            "items_per_row", "start_tab", "ask_before_removing", "video_apps", "video_sort", "language", "ai_companies",
        ) + AiJob.entries.map { MODEL + it.name }
        val KNOWN = IN_BACKUP + LAST_BACKUP
    }
}
