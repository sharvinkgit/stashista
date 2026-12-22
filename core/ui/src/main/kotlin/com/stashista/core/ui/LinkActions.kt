package com.stashista.core.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.SourceAbility
import com.stashista.core.ui.share.AddToProfileSheet
import com.stashista.core.ui.share.ShareLinkSheet
import com.stashista.core.ui.shell.AppTextField

/** Everything the long-press menu and the multi-select bar can ask for. The screen decides what each one does. */
enum class LinkAction(@StringRes val label: Int) {
    OPEN(R.string.action_open),
    OPEN_EXTERNAL(R.string.action_open_external),
    SHARE(R.string.action_share),
    ADD_TO_PROFILE(R.string.action_add_to_profile),
    SEND_TO_AI(R.string.action_send_to_ai),
    MOVE(R.string.action_move),
    ADD_TO_FOLDERS(R.string.action_add_to_folders),
    REMOVE_TAG(R.string.action_remove_tag),
    MOVE_TO_PRODUCTS(R.string.action_to_products),
    MOVE_TO_WEBSITES(R.string.action_to_websites),
    EDIT_TITLE(R.string.action_edit_title),
    REPROCESS(R.string.action_reprocess),
    REFRESH_PRICE(R.string.action_refresh_price),
    ADD_TO_CART(R.string.action_add_cart),
    REMOVE_FROM_CART(R.string.action_remove_cart),
    MARK_ORDERED(R.string.action_mark_ordered),
    REMOVE_FROM_ORDERS(R.string.action_remove_orders),
    REMOVE_FROM_PROFILE(R.string.action_remove_profile),
    COPY_TO_LIBRARY(R.string.action_copy_library),
    DELETE(R.string.action_delete),
}

/**
 * The menu for one link, in v1.2 order (PARITY E01). What shows follows [abilities], so the library, a profile and a
 * staged list share one sheet. [tag] is the folder the link is listed under when that is only a tag.
 */
fun linkActionsFor(link: LinkItem, abilities: Set<SourceAbility>, tag: String? = null): List<LinkAction> = buildList {
    add(LinkAction.OPEN)
    add(LinkAction.OPEN_EXTERNAL)
    val edit = SourceAbility.EDIT_LINKS in abilities
    if (SourceAbility.SHARE in abilities) add(LinkAction.SHARE)
    if (edit) add(LinkAction.ADD_TO_PROFILE)
    add(LinkAction.SEND_TO_AI)
    if (SourceAbility.ORGANIZE in abilities) {
        add(LinkAction.MOVE)
        add(LinkAction.ADD_TO_FOLDERS)
        if (tag != null) add(LinkAction.REMOVE_TAG)
    }
    if (edit) {
        if (link.category != LinkCategory.PRODUCT && link.category != LinkCategory.SOCIAL && !link.isImage) add(LinkAction.MOVE_TO_PRODUCTS)
        if (link.category != LinkCategory.WEBSITE) add(LinkAction.MOVE_TO_WEBSITES)
        add(LinkAction.EDIT_TITLE)
        add(LinkAction.REPROCESS)
        if (link.category == LinkCategory.PRODUCT) {
            add(LinkAction.REFRESH_PRICE)
            if (link.isOrder) add(LinkAction.REMOVE_FROM_ORDERS) else {
                add(if (link.inCart) LinkAction.REMOVE_FROM_CART else LinkAction.ADD_TO_CART)
                add(LinkAction.MARK_ORDERED)
            }
        }
    }
    if (SourceAbility.REMOVE_FROM_PROFILE in abilities) add(LinkAction.REMOVE_FROM_PROFILE)
    if (SourceAbility.COPY_OUT in abilities) add(LinkAction.COPY_TO_LIBRARY)
    if (edit) add(LinkAction.DELETE)
}

/** What the multi-select bar offers for [abilities]. */
fun selectionActionsFor(abilities: Set<SourceAbility>): List<LinkAction> = buildList {
    if (SourceAbility.SHARE in abilities) add(LinkAction.SHARE)
    if (SourceAbility.EDIT_LINKS in abilities) add(LinkAction.ADD_TO_PROFILE)
    if (SourceAbility.ORGANIZE in abilities) { add(LinkAction.MOVE); add(LinkAction.ADD_TO_FOLDERS) }
    if (SourceAbility.REMOVE_FROM_PROFILE in abilities) add(LinkAction.REMOVE_FROM_PROFILE)
    if (SourceAbility.COPY_OUT in abilities) add(LinkAction.COPY_TO_LIBRARY)
    if (SourceAbility.EDIT_LINKS in abilities) add(LinkAction.DELETE)
}

internal fun LinkAction.icon(): ImageVector = when (this) {
    LinkAction.OPEN -> StashistaIcons.Browser
    LinkAction.OPEN_EXTERNAL -> StashistaIcons.OpenExternal
    LinkAction.SHARE -> StashistaIcons.Share
    LinkAction.ADD_TO_PROFILE -> StashistaIcons.Person
    LinkAction.SEND_TO_AI -> StashistaIcons.Send
    LinkAction.MOVE, LinkAction.ADD_TO_FOLDERS -> StashistaIcons.Folder
    LinkAction.MOVE_TO_PRODUCTS -> StashistaIcons.Products
    LinkAction.MOVE_TO_WEBSITES -> StashistaIcons.Websites
    LinkAction.EDIT_TITLE -> StashistaIcons.Edit
    LinkAction.REPROCESS, LinkAction.REFRESH_PRICE -> StashistaIcons.Refresh
    LinkAction.ADD_TO_CART -> StashistaIcons.Cart
    LinkAction.MARK_ORDERED -> StashistaIcons.CheckCircle
    LinkAction.COPY_TO_LIBRARY -> StashistaIcons.Add
    LinkAction.REMOVE_TAG, LinkAction.REMOVE_FROM_CART, LinkAction.REMOVE_FROM_ORDERS,
    LinkAction.REMOVE_FROM_PROFILE -> StashistaIcons.Remove
    LinkAction.DELETE -> StashistaIcons.Delete
}

@Composable
internal fun LinkAction.text(tag: String? = null): String =
    if (this == LinkAction.REMOVE_TAG) stringResource(label, tag.orEmpty()) else stringResource(label)

/**
 * Long-press menu as a bottom sheet. Delete asks first and Edit title opens its own dialog; Share and Add to profile
 * open their own sheets here ([onCreateProfile] runs when the user wants a new profile); every other row calls
 * [onAction] and closes the sheet. Blank titles are never sent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkActionsSheet(
    link: LinkItem,
    actions: List<LinkAction>,
    onAction: (LinkAction) -> Unit,
    onEditTitle: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String? = null,
    onCreateProfile: () -> Unit = {},
) {
    var asking by remember { mutableStateOf<LinkAction?>(null) }
    val ask = LocalAskBeforeRemoving.current
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    // The menu gives way to the sheet it opened; closing that one closes both.
    if (asking != LinkAction.SHARE && asking != LinkAction.ADD_TO_PROFILE) {
        ModalBottomSheet(
            onDismiss,
            modifier,
            sheetMaxWidth = Sizes.sheetMaxWidth,
            containerColor = StashistaTheme.colors.surface,
            contentColor = StashistaTheme.colors.text,
            shape = StashistaTheme.shapes.menu,
        ) {
            ScaledText {
                LinkActionsContent(link, actions, tag) {
                    if (it in OWN_PANELS && (ask || it != LinkAction.DELETE)) asking = it else { onAction(it); onDismiss() }
                }
            }
        }
    }
    when (asking) {
        LinkAction.SHARE -> ShareLinkSheet(link, onDismiss, modifier)
        LinkAction.ADD_TO_PROFILE -> AddToProfileSheet(setOf(link.id), onCreateProfile, onDismiss, modifier)
        LinkAction.DELETE -> StashistaDialog({ asking = null }) {
            DeleteLinkPanel(link.title, { onAction(LinkAction.DELETE); onDismiss() }, { asking = null })
        }
        LinkAction.EDIT_TITLE -> StashistaDialog({ asking = null }) {
            EditTitlePanel(link.title, { onEditTitle(it); onDismiss() }, { asking = null })
        }
        else -> Unit
    }
}

private val OWN_PANELS = setOf(LinkAction.DELETE, LinkAction.EDIT_TITLE, LinkAction.SHARE, LinkAction.ADD_TO_PROFILE)

@Composable
internal fun LinkActionsContent(
    link: LinkItem,
    actions: List<LinkAction>,
    tag: String?,
    modifier: Modifier = Modifier,
    onAction: (LinkAction) -> Unit,
) {
    val colors = StashistaTheme.colors
    val sheetName = stringResource(R.string.link_actions_sheet, link.title)
    Column(
        modifier.fillMaxWidth().semantics { paneTitle = sheetName }.verticalScroll(rememberScrollState()).padding(bottom = Spacing.l),
    ) {
        Column(Modifier.padding(horizontal = Spacing.l, vertical = Spacing.s)) {
            Text(link.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = colors.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(link.siteName(), style = MaterialTheme.typography.bodySmall, color = colors.text2, maxLines = 1)
        }
        actions.forEach { action ->
            val tint = if (action == LinkAction.DELETE) colors.error else colors.text
            val label = action.text(tag)
            Row(
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = Spacing.touchTarget)
                    .clickable(role = Role.Button) { onAction(action) }
                    .padding(horizontal = Spacing.l, vertical = Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.l),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(action.icon(), null, Modifier.size(Spacing.icon), tint = if (action == LinkAction.DELETE) tint else colors.text2)
                Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
            }
        }
    }
}

@Composable
internal fun DeleteLinkPanel(title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    DialogPanel(stringResource(R.string.delete_link_title), stringResource(R.string.action_delete), onConfirm, onDismiss) {
        Text(stringResource(R.string.delete_link_body, title), style = MaterialTheme.typography.bodyLarge, color = StashistaTheme.colors.text2)
    }
}

/** Blank is not saved (PARITY E05); the repository locks the title against scraping and AI. */
@Composable
internal fun EditTitlePanel(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initial) }
    DialogPanel(
        stringResource(R.string.edit_title_title), stringResource(R.string.save), { onSave(text.trim()) }, onDismiss,
        confirmEnabled = text.isNotBlank(),
    ) {
        AppTextField(text, { text = it.take(MAX_TITLE) }, label = stringResource(R.string.edit_title_label), singleLine = false)
    }
}

private const val MAX_TITLE = 200
