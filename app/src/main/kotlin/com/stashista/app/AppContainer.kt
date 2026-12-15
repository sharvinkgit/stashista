package com.stashista.app

import android.content.Context
import com.stashista.core.data.SqliteCreatorRepository
import com.stashista.core.data.SqliteFolderRepository
import com.stashista.core.data.SqliteHistoryRepository
import com.stashista.core.data.SqliteLinkRepository
import com.stashista.core.data.SqlitePendingRepository
import com.stashista.core.data.SqlitePersonalDetailsRepository
import com.stashista.core.data.SqliteSettingsRepository
import com.stashista.core.data.SqliteSitePriceRepository
import com.stashista.core.data.StashistaDatabase
import com.stashista.core.model.AppServices
import com.stashista.core.model.SafeLog
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.security.KeystoreSecretStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Builds every service once (PLAN section 3). Nothing here touches the disk on the calling thread: the database opens on
 * first use, on its own threads. [scope] belongs to the app and lives as long as the process.
 *
 * shortcut: the repositories and the secret store are real. Profiles, AI, pipeline, sharing, backup, shred and the other
 * services that have no real version yet are the in-memory fakes from `:core:model` test fixtures; each task that
 * builds one swaps it in below.
 */
class AppContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val database = StashistaDatabase(context)
    private val folders = SqliteFolderRepository(database)
    private val links = SqliteLinkRepository(database, scope)
    private val pending = SqlitePendingRepository(database)

    val services: AppServices = FakeAppServices(
        pending = pending,
        links = links,
        folders = folders,
        creators = SqliteCreatorRepository(database),
        sitePrices = SqliteSitePriceRepository(database),
        history = SqliteHistoryRepository(database),
        personalDetails = SqlitePersonalDetailsRepository(database, KeystoreSecretStore()),
        settings = SqliteSettingsRepository(database, scope),
    )

    init {
        scope.launch(Dispatchers.IO) {
            try {
                folders.seedDefaults()
            } catch (e: Exception) {
                // The app still opens; the default folders are tried again at the next start.
                SafeLog.e("AppContainer", "Could not create the default folders", e)
            }
        }
    }
}
