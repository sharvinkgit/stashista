package com.stashista.core.ui.share

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.MyProfile
import com.stashista.core.ui.LocalAppServices
import com.stashista.core.ui.R
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.avatar.UserAvatar
import kotlinx.coroutines.launch

private const val PROFILE_LIMIT = 3

/**
 * Pick one of my profiles to add [linkIds] to. After a tap the sheet says "Added to <name>" and offers Done, so the
 * answer is seen and announced without a snack bar. "Create profile" shows while there are fewer than 3.
 */
@Composable
fun AddToProfileSheet(linkIds: Set<Long>, onCreateProfile: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val services = LocalAppServices.current
    val profiles by remember { services.profiles.observeMine() }.collectAsState(null)
    val scope = rememberCoroutineScope()
    var added by remember { mutableStateOf<String?>(null) }
    AppSheet(stringResource(R.string.profile_add_title), onDismiss, modifier) {
        AddToProfileContent(
            profiles, added,
            onPick = { profile ->
                scope.launch {
                    services.profiles.addLinks(profile.id, linkIds.filter { it > 0 })
                    added = profile.name
                }
            },
            onCreate = { onCreateProfile(); onDismiss() },
            onDone = onDismiss,
        )
    }
}

@Composable
internal fun AddToProfileContent(
    profiles: List<MyProfile>?,
    added: String?,
    onPick: (MyProfile) -> Unit,
    onCreate: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StashistaTheme.colors
    Column(modifier.fillMaxWidth().padding(bottom = Spacing.l)) {
        if (added != null) {
            Text(
                stringResource(R.string.profile_added, added),
                Modifier.padding(vertical = Spacing.m).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyLarge, color = colors.text,
            )
            PrimaryButton(stringResource(R.string.avatar_done), onDone, Modifier.fillMaxWidth())
            return@Column
        }
        if (profiles != null && profiles.isEmpty()) {
            Text(
                stringResource(R.string.profile_add_none), Modifier.padding(vertical = Spacing.s),
                style = MaterialTheme.typography.bodyMedium, color = colors.text2,
            )
        }
        profiles?.forEach { p ->
            SheetRow(p.name, { onPick(p) }, detail = pluralStringResource(R.plurals.profile_link_count, p.linkCount, p.linkCount)) {
                UserAvatar(p.photoFile, null, p.name, Spacing.touchTarget - Spacing.s)
            }
        }
        if (profiles != null && profiles.size < PROFILE_LIMIT) {
            SheetRow(stringResource(R.string.profile_create), onCreate) { RowIcon(StashistaIcons.Add) }
        }
    }
}
