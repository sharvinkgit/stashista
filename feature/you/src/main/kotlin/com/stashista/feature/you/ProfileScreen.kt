package com.stashista.feature.you

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.AppSettings
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.SettingsGroup
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.ShelfFilter
import com.stashista.core.ui.shell.BoxDivider
import com.stashista.core.ui.shell.BoxRow
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.RowBox
import java.util.Date

@Composable
fun ProfileScreen(services: AppServices, nav: AppNavigator) {
    val settings = services.settings.settings.collectAsStateWithLifecycle().value ?: AppSettings()
    var editing by rememberSaveable { mutableStateOf(false) }
    if (editing) {
        BackHandler { editing = false }
        EditProfileScreen(services) { editing = false }
    } else {
        val counts = youViewModel(services).counts.collectAsStateWithLifecycle().value
        ProfileContent(settings, counts, nav) { editing = true }
    }
}

@Composable
private fun ProfileContent(settings: AppSettings, counts: Counts?, nav: AppNavigator, onEdit: () -> Unit) {
    val colors = StashistaTheme.colors
    Page(stringResource(R.string.you_title), nav::back) {
        RowBox(Modifier.padding(top = Spacing.s)) {
            Row(
                Modifier.padding(horizontal = Spacing.m, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Picture(settings, 56.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        settings.username ?: stringResource(R.string.you_no_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.text,
                    )
                    Text(stringResource(R.string.you_on_phone), style = MaterialTheme.typography.bodySmall, color = colors.text2)
                }
                OutlineButton(stringResource(R.string.you_edit), onEdit, small = true)
            }
        }
        RowBox(Modifier.padding(top = Spacing.m)) {
            Entry(R.string.you_favourites, StashistaIcons.Heart, counts?.favourites) { nav.openFavourites() }
            BoxDivider()
            Entry(R.string.you_unwatched, StashistaIcons.PlayCircle, counts?.unwatched) {
                nav.openShelf(Shelf.VIDEOS, ShelfFilter(unseen = true))
            }
            BoxDivider()
            Entry(R.string.you_removed, StashistaIcons.Undo) { nav.openRemoved() }
            BoxDivider()
            val copy = settings.lastBackupAt?.let { DateFormat.getMediumDateFormat(LocalContext.current).format(Date(it)) }
                ?: stringResource(R.string.you_copy_none)
            Entry(R.string.you_copy, StashistaIcons.Cloud, value = copy) { nav.openSettings(SettingsGroup.BACKUP) }
            BoxDivider()
            Entry(R.string.you_settings, StashistaIcons.Settings) { nav.openSettings() }
        }
        RowBox(Modifier.padding(top = Spacing.m)) {
            Entry(R.string.you_folders, StashistaIcons.Folder) { nav.openFolders(FolderSourceRef.Library) }
            BoxDivider()
            Entry(R.string.you_my_collections, StashistaIcons.Grid) { nav.openProfiles(saved = false) }
            BoxDivider()
            Entry(R.string.you_received, StashistaIcons.People) { nav.openProfiles(saved = true) }
            BoxDivider()
            Entry(R.string.you_cart, StashistaIcons.Cart, counts?.cart) { nav.openCart() }
            BoxDivider()
            Entry(R.string.you_orders, StashistaIcons.Gift) { nav.openOrders() }
            BoxDivider()
            Entry(R.string.you_browser, StashistaIcons.Browser) { nav.openBrowser() }
        }
    }
}

@Composable
private fun Entry(
    title: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    count: Int? = null,
    value: String? = count?.toString(),
    onClick: () -> Unit,
) {
    BoxRow(stringResource(title), onClick = onClick, icon = icon, value = value, minHeight = Sizes.profileRow)
}
