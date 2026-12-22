// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.core.ui

import android.database.sqlite.SQLiteFullException
import androidx.compose.runtime.compositionLocalOf
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.Load
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/** Built once in :app; tests provide FakeAppServices. Reading it without a provider is a bug, so it fails loudly. */
val LocalAppServices = compositionLocalOf<AppServices> { error("LocalAppServices is not provided") }

/** The "Ask before removing" setting; :app provides it. */
val LocalAskBeforeRemoving = compositionLocalOf { true }

/**
 * Screens collect repository flows through this (PLAN section 3): Loading first, then Ready on every change. An
 * unexpected storage error ends only this flow as [Load.Failed], so one broken source cannot close another tab.
 */
fun <T> Flow<T>.asLoad(): Flow<Load<T>> =
    map<T, Load<T>> { Load.Ready(it) }
        .onStart { emit(Load.Loading) }
        .catch { e ->
            if (e is CancellationException) throw e
            emit(Load.Failed(if (e is SQLiteFullException) Failure.STORAGE_FULL else Failure.STORAGE))
        }
