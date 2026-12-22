package com.stashista.core.ui.share

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.MyProfile
import com.stashista.core.ui.LocalAppServices
import com.stashista.core.ui.R
import com.stashista.core.ui.avatar.UserAvatar
import kotlinx.coroutines.launch

private const val PROFILE_LIMIT = 3

/**
 * Pick one of my profiles to add [linkIds] to. After a tap the sheet says "Added to <name>" and offers Done, so the
 * answer is seen and announced without a snack bar. "Create profile" shows while there are fewer than 3.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToProfileSheet(linkIds: Set<Long>, onCreateProfile: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val services = LocalAppServices.current
    val profiles by remember { services.profiles.observeMine() }.collectAsState(null)
    val scope = rememberCoroutineScope()
    var added by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(
        onDismiss, modifier,
        containerColor = StashistaTheme.colors.surface,
        contentColor = StashistaTheme.colors.text,
        shape = StashistaTheme.shapes.menu,
    ) {
        ScaledText {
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
    val sheetName = stringResource(R.string.profile_add_title)
    Column(modifier.fillMaxWidth().semantics { paneTitle = sheetName }.verticalScroll(rememberScrollState()).padding(bottom = Spacing.l)) {
        Text(
            sheetName, Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s).semantics { heading() },
            style = MaterialTheme.typography.titleMedium, color = colors.text,
        )
        if (added != null) {
            Text(
                stringResource(R.string.profile_added, added),
                Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyLarge, color = colors.text,
            )
            Button(onDone, Modifier.padding(horizontal = Spacing.l).defaultMinSize(minHeight = Spacing.touchTarget), shape = StashistaTheme.shapes.button) {
                Text(stringResource(R.string.avatar_done))
            }
            return@Column
        }
        if (profiles != null && profiles.isEmpty()) {
            Text(
                stringResource(R.string.profile_add_none), Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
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
