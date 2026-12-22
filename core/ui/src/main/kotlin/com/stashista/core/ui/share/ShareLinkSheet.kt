package com.stashista.core.ui.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkPrivacyScanner
import com.stashista.core.model.Outcome
import com.stashista.core.model.PrivacyWarning
import com.stashista.core.model.ShareConfig
import com.stashista.core.model.ShareTarget
import com.stashista.core.model.SharedLinks
import com.stashista.core.ui.LocalAppServices
import com.stashista.core.ui.R
import com.stashista.core.ui.siteName

/**
 * Share one link: WhatsApp or any app get "title, new line, Stashista link"; the plain option sends the address alone.
 * A link that may hold a private code (or points to the user's own network) must be ticked before either Stashista
 * option is enabled. A link too long to encode offers only the plain option.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareLinkSheet(link: LinkItem, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val services = LocalAppServices.current
    // One small link: encoding is quick, and doing it here keeps the sheet's first frame complete.
    val payload = remember(link) { services.linkCodec.encode(SharedLinks.from(link)) }
    val warning = remember(link.url) { LinkPrivacyScanner.scan(link.url) }
    var error by remember { mutableStateOf(false) }
    fun report(result: Outcome<Unit>) {
        if (result is Outcome.Ok) onDismiss() else error = true
    }
    ModalBottomSheet(
        onDismiss, modifier,
        containerColor = StashistaTheme.colors.surface,
        contentColor = StashistaTheme.colors.text,
        shape = StashistaTheme.shapes.menu,
    ) {
        ScaledText {
            ShareLinkContent(
                link, payload != null, warning, services.sender.hasWhatsApp, error,
                onStashista = { target -> report(services.sender.sendText(link.title + "\n" + ShareConfig.LINK_PREFIX + payload, link.title, target)) },
                onPlain = { report(services.opener.sharePlain(link.url, link.title)) },
            )
        }
    }
}

@Composable
internal fun ShareLinkContent(
    link: LinkItem,
    canEncode: Boolean,
    warning: PrivacyWarning?,
    hasWhatsApp: Boolean,
    failed: Boolean,
    onStashista: (ShareTarget) -> Unit,
    onPlain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StashistaTheme.colors
    var ticked by rememberSaveable(link.id) { mutableStateOf(false) }
    val allowed = warning == null || ticked
    val sheetName = stringResource(R.string.share_link_title)
    Column(
        modifier.fillMaxWidth().semantics { paneTitle = sheetName }.verticalScroll(rememberScrollState()).padding(bottom = Spacing.l),
    ) {
        Column(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s)) {
            Text(link.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = colors.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(link.siteName(), style = MaterialTheme.typography.bodySmall, color = colors.text2, maxLines = 1)
        }
        if (warning != null && canEncode) {
            val tickLabel = stringResource(R.string.share_warn_tick)
            Surface(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s), shape = StashistaTheme.shapes.card, color = colors.errorContainer) {
                Column(Modifier.padding(Spacing.m)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.Top) {
                        Icon(StashistaIcons.Warning, null, Modifier.size(Spacing.icon), tint = colors.onErrorContainer)
                        Text(
                            stringResource(if (warning == PrivacyWarning.SECRET_IN_URL) R.string.share_warn_secret else R.string.share_warn_local),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onErrorContainer,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.touchTarget)
                            .toggleable(ticked, role = Role.Checkbox, onValueChange = { ticked = it }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(ticked, null)
                        Text(tickLabel, Modifier.padding(start = Spacing.s), style = MaterialTheme.typography.bodyLarge, color = colors.onErrorContainer)
                    }
                }
            }
        }
        if (canEncode) {
            val detail = stringResource(R.string.share_sub_stashista)
            if (hasWhatsApp) {
                SheetRow(stringResource(R.string.share_whatsapp), { onStashista(ShareTarget.WHATSAPP) }, detail = detail, enabled = allowed) { RowIcon(StashistaIcons.Send) }
            }
            SheetRow(stringResource(R.string.share_more_apps), { onStashista(ShareTarget.ANY_APP) }, detail = detail, enabled = allowed) { RowIcon(StashistaIcons.Share) }
        } else {
            Text(
                stringResource(R.string.share_too_long),
                Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s),
                style = MaterialTheme.typography.bodyMedium, color = colors.text2,
            )
        }
        SheetRow(stringResource(R.string.share_plain), onPlain, detail = stringResource(R.string.share_sub_plain)) { RowIcon(StashistaIcons.OpenExternal) }
        if (failed) {
            Text(
                stringResource(R.string.share_no_app),
                Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s).semantics { liveRegion = LiveRegionMode.Assertive },
                style = MaterialTheme.typography.bodyMedium, color = colors.error,
            )
        }
    }
}
