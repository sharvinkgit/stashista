package com.stashista.feature.you

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.LinkItem
import com.stashista.core.model.shelf.Facet
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.ShelfFilter
import com.stashista.core.model.shelf.TagNames
import com.stashista.core.ui.active
import com.stashista.core.ui.cards.MediaCard
import com.stashista.core.ui.cards.OtherRow
import com.stashista.core.ui.cards.cardColumns
import com.stashista.core.ui.cards.cardRows
import com.stashista.core.ui.failureText
import com.stashista.core.ui.menu.ItemMenuHost
import com.stashista.core.ui.menu.ItemSelectionBar
import com.stashista.core.ui.menu.rememberItemMenuState
import com.stashista.core.ui.shell.HeadingRow
import com.stashista.core.ui.shell.StateMessage
import com.stashista.core.ui.shell.TitleBar
import com.stashista.core.ui.shell.ToastHost
import com.stashista.core.ui.shell.ToastMessage

@Composable
fun FavouritesScreen(services: AppServices, nav: AppNavigator) {
    val vm = youViewModel(services)
    val groups = vm.favourites.collectAsStateWithLifecycle().value
    val problem = vm.problem.collectAsStateWithLifecycle().value
    val menu = rememberItemMenuState()
    val items = groups?.values?.flatten().orEmpty()
    BackHandler(menu.selection.active) { menu.clearSelection() }

    fun tap(link: LinkItem) = if (menu.selection.active) menu.select(link.id) else { vm.open(link); Unit }
    fun tag(shelf: Shelf): (String) -> Unit = { nav.openShelf(shelf, ShelfFilter(picks = mapOf(Facet.TAGS to setOf(it)))) }

    BoxWithConstraints(Modifier.fillMaxSize().background(StashistaTheme.colors.background).windowInsetsPadding(WindowInsets.statusBars)) {
        val columns = cardColumns(maxWidth)
        Column(Modifier.fillMaxSize()) {
            if (menu.selection.active) ItemSelectionBar(menu, items) else TitleBar(stringResource(R.string.you_favourites), nav::back)
            LazyColumn(contentPadding = PaddingValues(bottom = Spacing.xxxl)) {
                if (groups != null && groups.isEmpty()) {
                    item(key = "empty") {
                        StateMessage(stringResource(R.string.you_fav_empty_title), stringResource(R.string.you_fav_empty_body))
                    }
                }
                groups?.forEach { (shelf, links) ->
                    item(key = shelf.name) {
                        HeadingRow(
                            stringResource(
                                when (shelf) {
                                    Shelf.VIDEOS -> R.string.you_videos
                                    Shelf.SHOPPING -> R.string.you_shopping
                                    Shelf.OTHERS -> R.string.you_others
                                },
                            ),
                        )
                    }
                    if (shelf == Shelf.OTHERS) {
                        items(links, key = { it.id }) { link ->
                            OtherRow(
                                link,
                                remember(link) { TagNames.of(link) },
                                onOpen = { tap(link) },
                                onOptions = { menu.open(link) },
                                onFavourite = { vm.favourite(link) },
                                onTag = tag(shelf),
                                modifier = Modifier.padding(start = Spacing.screenEdge, end = Spacing.screenEdge, bottom = Spacing.gridGap),
                                selected = link.id in menu.selection.selectedIds,
                            )
                        }
                    } else {
                        cardRows(links, columns, itemKey = { it.id }) { link ->
                            MediaCard(
                                link,
                                remember(link) { TagNames.of(link) },
                                onOpen = { tap(link) },
                                onOptions = { menu.open(link) },
                                onFavourite = { vm.favourite(link) },
                                onTag = tag(shelf),
                                selected = link.id in menu.selection.selectedIds,
                            )
                        }
                    }
                }
            }
        }
        val text = problem?.let { failureText(it) }
        val failed = remember(text) { text?.let { ToastMessage(it) } }
        ToastHost(
            menu.toast ?: failed,
            onDone = { if (menu.toast != null) menu.toastDone() else vm.problem.value = null },
            Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.s),
        )
    }
    ItemMenuHost(menu, onEdit = nav::editItem, onViewCart = nav::openCart, onCreateCollection = { nav.editProfile() })
}
