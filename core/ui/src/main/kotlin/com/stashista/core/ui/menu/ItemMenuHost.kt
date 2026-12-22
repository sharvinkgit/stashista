package com.stashista.core.ui.menu

import com.stashista.core.ui.shownTag
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import com.stashista.core.designsystem.Motion
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkItem
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.Shelves
import com.stashista.core.ui.FolderPickerDialog
import com.stashista.core.ui.LocalAppServices
import com.stashista.core.ui.R
import com.stashista.core.ui.share.AddToProfileSheet
import com.stashista.core.ui.share.ShareLinkSheet
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.SheetChoice

/** A title from a web page can be very long; the sheet shows its start. */
private const val TITLE_SHOWN = 120

/**
 * Draws the three-dot sheet of [state] and everything it leads to, and runs the actions itself through
 * `LocalAppServices`. It draws only sheets and dialogs, so it can sit anywhere in the screen.
 *
 * @param onEdit open the Edit sheet of this item (`AppNavigator.editItem`).
 * @param onViewCart the "View cart" button of the "Added to cart" message.
 * @param onCreateCollection the user wants a new collection (`AppNavigator.editProfile`).
 */
@Composable
fun ItemMenuHost(state: ItemMenuState, onEdit: (Long) -> Unit, onViewCart: () -> Unit, onCreateCollection: () -> Unit = {}) {
    val services = LocalAppServices.current
    val context = LocalContext.current.applicationContext
    val viewCart by rememberUpdatedState(onViewCart)
    DisposableEffect(state) {
        state.viewCart = { viewCart() }
        onDispose { state.viewCart = {} }
    }
    val actions = remember(state, services) { ItemActions(services, context, state) }
    val abilities = remember(state.source) { services.folderSources.open(state.source).abilities.forMenu(state.source) }

    state.menu?.let { open ->
        key(open) {
            var more by remember { mutableStateOf(false) }
            val haptic = LocalHapticFeedback.current
            LaunchedEffect(Unit) { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
            AppSheet(open.link.title.take(TITLE_SHOWN), { state.menu = null }) {
                OptionPages(open.link, menuRows(open.link, abilities, open.tag), open.tag, more) { row ->
                    when (row) {
                        null -> more = false
                        MenuRow.MORE -> more = true
                        else -> {
                            state.menu = null
                            if (row == MenuRow.EDIT) onEdit(open.link.id) else actions.run(row, listOf(open.link), open.tag)
                        }
                    }
                }
            }
        }
    }

    val close = { state.ask = null }
    when (val ask = state.ask) {
        null -> Unit
        is Ask.Remove -> AppSheet(
            pluralStringResource(R.plurals.menu_remove_title, ask.links.size, ask.links.size), close,
        ) { RemoveQuestion(ask.links, onKeep = close, onRemove = { close(); actions.remove(ask.links) }) }
        is Ask.Folders -> {
            val folders by remember { services.folders.observeAll() }.collectAsState(emptyList())
            FolderPickerDialog(
                folders.map { it.path },
                multi = ask.multi,
                mainFolder = ask.links.singleOrNull()?.folderPath?.takeIf { ask.multi },
                onCreate = actions::createFolder,
                onDismiss = close,
                onDone = { close(); actions.move(ask.links, it, ask.multi) },
            )
        }
        is Ask.Share -> ShareLinkSheet(ask.link, close)
        is Ask.Collection -> AddToProfileSheet(ask.ids, onCreateCollection, close)
    }
}

/** Page one, or page two after "More options"; [onRow] gets null for Back. */
@Composable
internal fun OptionPages(link: LinkItem, rows: MenuRows, tag: String?, more: Boolean, onRow: (MenuRow?) -> Unit) {
    val move = Motion.spec<IntOffset>(Motion.TAB)
    AnimatedContent(
        more,
        transitionSpec = {
            val side = if (targetState) 1 else -1
            slideInHorizontally(move) { it * side } togetherWith slideOutHorizontally(move) { -it * side }
        },
        label = "options page",
    ) { second ->
        Column {
            if (second) SheetChoice(stringResource(R.string.shell_back), { onRow(null) }, icon = StashistaIcons.Back)
            (if (second) rows.more else rows.first).forEach { row ->
                SheetChoice(row.label(link, tag), { onRow(row) }, icon = row.icon(), danger = row == MenuRow.REMOVE)
            }
        }
    }
}

@Composable
internal fun ColumnScope.RemoveQuestion(links: List<LinkItem>, onKeep: () -> Unit, onRemove: () -> Unit) {
    val colors = StashistaTheme.colors
    val one = links.singleOrNull()
    Text(
        if (one != null) stringResource(R.string.menu_remove_body, one.title.take(TITLE_SHOWN)) else stringResource(R.string.menu_remove_body_many),
        color = colors.text2, style = MaterialTheme.typography.bodyMedium,
    )
    Column(Modifier.fillMaxWidth().padding(top = Spacing.m), Arrangement.spacedBy(Spacing.s)) {
        PrimaryButton(stringResource(R.string.menu_keep), onKeep, Modifier.fillMaxWidth())
        OutlineButton(stringResource(R.string.menu_remove), onRemove, Modifier.fillMaxWidth(), danger = true)
    }
}

@Composable
internal fun MenuRow.label(link: LinkItem, tag: String?): String {
    val video = Shelves.of(link) == Shelf.VIDEOS
    return when (this) {
        MenuRow.EDIT -> stringResource(R.string.menu_edit)
        MenuRow.COPY -> stringResource(R.string.menu_copy)
        MenuRow.CART_ADD -> stringResource(R.string.action_add_cart)
        MenuRow.CART_REMOVE -> stringResource(R.string.action_remove_cart)
        MenuRow.SHARE -> stringResource(R.string.action_share)
        MenuRow.REMOVE_FROM_COLLECTION -> stringResource(R.string.menu_remove_collection)
        MenuRow.COPY_TO_LIBRARY -> stringResource(R.string.menu_copy_library)
        MenuRow.MORE -> stringResource(R.string.menu_more)
        MenuRow.REMOVE -> stringResource(R.string.menu_remove_from_app, stringResource(R.string.app_name))
        MenuRow.SEEN -> stringResource(if (video) R.string.menu_watched else R.string.menu_read)
        MenuRow.NOT_SEEN -> stringResource(if (video) R.string.menu_not_watched else R.string.menu_not_read)
        MenuRow.BROWSER -> stringResource(R.string.menu_browser)
        MenuRow.COLLECTION -> stringResource(R.string.profile_add_title)
        MenuRow.MOVE_FOLDER -> stringResource(R.string.action_move)
        MenuRow.ADD_FOLDERS -> stringResource(R.string.action_add_to_folders)
        MenuRow.REMOVE_TAG -> stringResource(R.string.action_remove_tag, shownTag(FolderNormalizer.nameOf(tag.orEmpty())))
        MenuRow.SEND_TO_AI -> stringResource(R.string.action_send_to_ai)
        MenuRow.TO_SHOPPING -> stringResource(R.string.menu_to_shopping)
        MenuRow.TO_OTHERS -> stringResource(R.string.menu_to_others)
        MenuRow.REPROCESS -> stringResource(R.string.menu_reprocess)
        MenuRow.REFRESH_PRICE -> stringResource(R.string.action_refresh_price)
        MenuRow.ORDERED -> stringResource(R.string.action_mark_ordered)
        MenuRow.NOT_ORDERED -> stringResource(R.string.action_remove_orders)
        MenuRow.SELECT -> stringResource(R.string.menu_select)
    }
}

internal fun MenuRow.icon(): ImageVector = when (this) {
    MenuRow.EDIT -> StashistaIcons.Tag
    MenuRow.COPY -> StashistaIcons.Copy
    MenuRow.CART_ADD, MenuRow.CART_REMOVE -> StashistaIcons.Cart
    MenuRow.SHARE -> StashistaIcons.Share
    MenuRow.REMOVE_FROM_COLLECTION, MenuRow.REMOVE_TAG, MenuRow.NOT_ORDERED -> StashistaIcons.Remove
    MenuRow.COPY_TO_LIBRARY -> StashistaIcons.Add
    MenuRow.MORE -> StashistaIcons.MoreAcross
    MenuRow.REMOVE -> StashistaIcons.Delete
    MenuRow.SEEN, MenuRow.NOT_SEEN -> StashistaIcons.Check
    MenuRow.BROWSER -> StashistaIcons.OpenExternal
    MenuRow.COLLECTION -> StashistaIcons.People
    MenuRow.MOVE_FOLDER, MenuRow.ADD_FOLDERS -> StashistaIcons.Folder
    MenuRow.SEND_TO_AI -> StashistaIcons.Spark
    MenuRow.TO_SHOPPING -> StashistaIcons.Products
    MenuRow.TO_OTHERS -> StashistaIcons.Websites
    MenuRow.REPROCESS, MenuRow.REFRESH_PRICE -> StashistaIcons.Refresh
    MenuRow.ORDERED -> StashistaIcons.CheckCircle
    MenuRow.SELECT -> StashistaIcons.CheckCircle
}
