package com.stashista.feature.you

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.LinkItem
import com.stashista.core.model.SiteNames
import com.stashista.core.ui.LinkImage
import com.stashista.core.ui.cards.otherDetail
import com.stashista.core.ui.failureText
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.RowBox
import com.stashista.core.ui.shell.StateMessage
import com.stashista.core.ui.shell.TitleBar
import com.stashista.core.ui.shell.ToastHost
import com.stashista.core.ui.shell.ToastMessage

/** [asking] value for "Empty": everything, not one item. */
private const val ALL = -1L

/** Things stay here until the person deletes them (REDESIGN 1). */
@Composable
fun RemovedScreen(services: AppServices, nav: AppNavigator) {
    val vm = youViewModel(services)
    val removed = vm.removed.collectAsStateWithLifecycle().value
    val problem = vm.problem.collectAsStateWithLifecycle().value
    val broughtBack = vm.broughtBack.collectAsStateWithLifecycle().value
    var asking by rememberSaveable { mutableStateOf<Long?>(null) }

    Box(Modifier.fillMaxSize().background(StashistaTheme.colors.background).windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.fillMaxSize()) {
            TitleBar(stringResource(R.string.you_removed), nav::back) {
                if (!removed.isNullOrEmpty()) {
                    OutlineButton(stringResource(R.string.you_empty), { asking = ALL }, small = true, danger = true)
                }
            }
            LazyColumn(contentPadding = PaddingValues(bottom = Spacing.xxxl)) {
                if (removed != null && removed.isEmpty()) {
                    item(key = "empty") {
                        StateMessage(stringResource(R.string.you_removed_empty_title), stringResource(R.string.you_removed_note))
                    }
                }
                if (!removed.isNullOrEmpty()) {
                    item(key = "note") {
                        Text(
                            stringResource(R.string.you_removed_note),
                            Modifier.padding(horizontal = Spacing.screenEdge, vertical = Spacing.s),
                            style = MaterialTheme.typography.bodySmall,
                            color = StashistaTheme.colors.text2,
                        )
                    }
                }
                items(removed.orEmpty(), key = { it.link.id }) { item ->
                    RemovedRow(item.link, { vm.bringBack(item.link.id) }, { asking = item.link.id })
                }
            }
        }
        val failed = problem?.let { failureText(it) }
        val text = failed ?: stringResource(R.string.you_brought_back).takeIf { broughtBack }
        val message = remember(text) { text?.let { ToastMessage(it) } }
        ToastHost(
            message,
            onDone = { if (problem != null) vm.problem.value = null else vm.broughtBack.value = false },
            Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.s),
        )
    }

    asking?.let { id ->
        val close = { asking = null }
        AppSheet(stringResource(if (id == ALL) R.string.you_ask_all else R.string.you_ask_one), close) {
            Text(
                stringResource(R.string.you_ask_body),
                Modifier.padding(vertical = Spacing.s),
                style = MaterialTheme.typography.bodyMedium,
                color = StashistaTheme.colors.text2,
            )
            PrimaryButton(stringResource(R.string.you_keep), close, Modifier.fillMaxWidth())
            OutlineButton(
                stringResource(R.string.you_delete),
                { close(); vm.purge(id.takeIf { it != ALL }) },
                Modifier.fillMaxWidth().padding(top = Spacing.s),
                danger = true,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemovedRow(link: LinkItem, onBringBack: () -> Unit, onDelete: () -> Unit) {
    val colors = StashistaTheme.colors
    val back = stringResource(R.string.you_bring_back_of, link.title)
    val delete = stringResource(R.string.you_delete_of, link.title)
    RowBox(Modifier.padding(start = Spacing.screenEdge, end = Spacing.screenEdge, bottom = Spacing.gridGap)) {
        Column(Modifier.padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
                LinkImage(
                    link.imageUrl, link.domain,
                    Modifier.size(Sizes.otherTile).clip(RoundedCornerShape(Sizes.otherTileCorner)),
                )
                Column(Modifier.weight(1f)) {
                    Text(link.title, style = MaterialTheme.typography.bodyMedium, color = colors.text, maxLines = 2)
                    Text(
                        link.socialApp ?: otherDetail(link).ifBlank { SiteNames.nameOf(link.domain) },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.text2,
                        maxLines = 1,
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                OutlineButton(
                    stringResource(R.string.you_bring_back),
                    onBringBack,
                    Modifier.semantics { contentDescription = back },
                    small = true,
                )
                OutlineButton(
                    stringResource(R.string.you_delete),
                    onDelete,
                    Modifier.semantics { contentDescription = delete },
                    small = true,
                    danger = true,
                )
            }
        }
    }
}
