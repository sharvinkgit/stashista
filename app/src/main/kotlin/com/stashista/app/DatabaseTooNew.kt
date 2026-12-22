package com.stashista.app

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stashista.core.data.StashistaDatabase
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaLogo
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.ui.R as CoreR

/**
 * Whether the saved data is from a newer version of the app. Asked before anything else opens the database, so that
 * nothing can crash on it; only the version number is read.
 */
fun madeByNewerVersion(context: Context): Boolean {
    val file = context.getDatabasePath(StashistaDatabase.FILE_NAME)
    if (!file.exists()) return false
    val flags = SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING or SQLiteDatabase.NO_LOCALIZED_COLLATORS
    return try {
        // An empty error handler: the default one deletes a file it cannot read.
        SQLiteDatabase.openDatabase(file.path, null, flags, DatabaseErrorHandler {}).use { it.version > StashistaDatabase.VERSION }
    } catch (e: SQLiteException) {
        false // the normal way in reports it
    }
}

/** Shown in place of the app. Nothing is read, changed or deleted. */
@Composable
fun DatabaseTooNewScreen() {
    val colors = StashistaTheme.colors
    Column(
        Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.m, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StashistaLogo(Modifier.size(64.dp))
        Text(
            stringResource(R.string.too_new_title, stringResource(CoreR.string.app_name)),
            Modifier.semantics { heading() },
            color = colors.text,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text(stringResource(R.string.too_new_body), color = colors.text2, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}
