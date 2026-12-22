// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.feature.profiles

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.CopyResult
import com.stashista.core.model.FolderSource
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderSourceRefs
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.SharedLinks
import com.stashista.core.model.SourceAbility
import com.stashista.core.model.SourceInfo
import com.stashista.core.model.UrlSafety
import com.stashista.core.ui.FolderPickerDialog
import com.stashista.core.ui.LinkImage
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.LocalLinkImageLoader
import com.stashista.core.ui.active
import com.stashista.core.ui.asLoad
import com.stashista.core.ui.cards.MediaCard
import com.stashista.core.ui.cards.OtherRow
import com.stashista.core.ui.cards.cardColumns
import com.stashista.core.ui.cards.cardRows
import com.stashista.core.ui.menu.ItemMenuHost
import com.stashista.core.ui.menu.ItemSelectionBar
import com.stashista.core.ui.menu.rememberItemMenuState
import com.stashista.core.ui.share.AddToProfileSheet
import com.stashista.core.ui.share.ShareLinkSheet
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.FilterChip
import com.stashista.core.ui.shell.IconTouch
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.RowBox
import com.stashista.core.ui.shell.SearchField
import com.stashista.core.ui.shell.SheetChoice
import com.stashista.core.ui.shell.StateMessage
import com.stashista.core.ui.shell.TitleBar
import com.stashista.core.ui.shell.ToastHost
import com.stashista.core.ui.subfolderOptions
import java.text.DateFormat
import java.util.Date

private val ids = listSaver<Set<Long>, Long>({ it.toList() }, { it.toSet() })

/** One collection: mine, a received one, or the preview of a file that is not saved yet. */
@Composable
internal fun SourceScreen(services: AppServices, nav: AppNavigator, key: String, initialPath: String? = null) {
    val ref = remember(key) { FolderSourceRefs.decode(key) }
    if (ref == null || ref == FolderSourceRef.Library) {
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    val source = remember(ref) { services.folderSources.open(ref) }
    var path by rememberSaveable { mutableStateOf(initialPath) }
    var info by remember { mutableStateOf<SourceInfo?>(null) }
    LaunchedEffect(source) { source.observeInfo().collect { if (it == null) nav.back() else info = it } }
    val load = remember(source, path) { source.observeLinks(path).asLoad() }.collectAsStateWithLifecycle(Load.Loading).value
    var adding by rememberSaveable { mutableStateOf(false) }

    val shown = info ?: return
    if (ref is FolderSourceRef.MyProfile) {
        if (adding) AddLinks(services, ref.id, source) { adding = false }
        else MyCollection(services, nav, source, ref.id, shown, load, path, { path = it }, { adding = true })
    } else {
        Received(services, nav, source, shown, load, path) { path = it }
    }
}

/** "About", the folder chips and the count, above the links of any collection. */
@Composable
private fun Header(line: String?, about: String?, path: String?, links: List<LinkItem>, onPath: (String?) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    val folders = remember(path, links) { subfolderOptions(path, links) }
    Column {
        if (line != null) Note(line)
        Note(pluralStringResource(R.plurals.coll_links, links.size, links.size))
        if (!about.isNullOrBlank()) {
            Text(about, Modifier.block(), style = MaterialTheme.typography.bodyMedium, color = StashistaTheme.colors.text)
        }
        Row(Modifier.block(), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            path?.let {
                FilterChip(
                    it.substringAfterLast('/'), { onPath(it.substringBeforeLast('/', "").ifEmpty { null }) }, selected = true,
                    trailing = StashistaIcons.Close, spoken = stringResource(R.string.coll_leave_folder, it.substringAfterLast('/')),
                )
            }
            if (folders.isNotEmpty()) {
                FilterChip(
                    stringResource(R.string.coll_all_folders), { choosing = true },
                    icon = StashistaIcons.Folder, trailing = StashistaIcons.ChevronDown,
                )
            }
        }
    }
    if (choosing) {
        AppSheet(stringResource(R.string.coll_all_folders), { choosing = false }) {
            folders.forEach {
                SheetChoice(stringResource(R.string.coll_folder_count, it.name, it.count), { choosing = false; onPath(it.path) })
            }
        }
    }
}

@Composable
private fun MyCollection(
    services: AppServices,
    nav: AppNavigator,
    source: FolderSource,
    id: Long,
    info: SourceInfo,
    load: Load<List<LinkItem>>,
    path: String?,
    onPath: (String?) -> Unit,
    onAdd: () -> Unit,
) {
    val menu = rememberItemMenuState(source.ref)
    val work = rememberWork()
    val links = (load as? Load.Ready)?.value.orEmpty()
    BackHandler(menu.selection.active) { menu.clearSelection() }
    fun open(link: LinkItem) {
        if (menu.selection.active) menu.select(link.id) else work { services.opener.openItem(link) }
    }
    fun favourite(link: LinkItem) = work { services.links.setFavourite(listOf(link.id), !link.favourite) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = cardColumns(maxWidth)
        Page(
            info.title, nav::back,
            actions = {
                IconTouch(StashistaIcons.Tag, stringResource(R.string.coll_edit), { nav.editProfile(id) })
                IconTouch(StashistaIcons.Share, stringResource(R.string.coll_share), { nav.openShare(source.ref) })
            },
            top = { if (menu.selection.active) ItemSelectionBar(menu, links) },
            bottom = {
                PrimaryButton(stringResource(R.string.coll_add_links), onAdd, Modifier.block(), icon = StashistaIcons.Add)
            },
        ) {
            if (load !is Load.Ready) {
                item { LoadContent(load, {}, stringResource(R.string.coll_failed), { false }, {}) {} }
                return@Page
            }
            item { Header(null, info.about, path, links, onPath) }
            if (links.isEmpty()) {
                item { StateMessage(stringResource(R.string.coll_empty_title), stringResource(R.string.coll_empty_body)) }
            }
            val (cards, rows) = links.partition { it.category == LinkCategory.PRODUCT || it.category == LinkCategory.SOCIAL }
            cardRows(cards, columns, { it.id }) { link ->
                MediaCard(
                    link, emptyList(), { open(link) }, { menu.open(link) }, { favourite(link) }, {},
                    selected = link.id in menu.selection.selectedIds,
                )
            }
            items(rows, key = { it.id }) { link ->
                OtherRow(
                    link, emptyList(), { open(link) }, { menu.open(link) }, { favourite(link) }, {},
                    Modifier.block(), selected = link.id in menu.selection.selectedIds,
                )
            }
        }
        ToastHost(menu.toast, menu::toastDone, Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.s))
    }
    ItemMenuHost(menu, onEdit = nav::editItem, onViewCart = nav::openCart, onCreateCollection = { nav.editProfile() })
}

/** Library links that are not in the collection yet. Only web links can be shared, so only those are offered. */
@Composable
private fun AddLinks(services: AppServices, id: Long, source: FolderSource, onDone: () -> Unit) {
    val library = remember { services.links.observeAll() }.collectAsStateWithLifecycle(emptyList()).value
    val inside = remember { source.observeLinks(null) }.collectAsStateWithLifecycle(emptyList()).value
    var query by rememberSaveable { mutableStateOf("") }
    var ticked by rememberSaveable(stateSaver = ids) { mutableStateOf(emptySet()) }
    val work = rememberWork()
    val have = inside.mapTo(HashSet()) { it.id }
    val offered = library.filter {
        it.id !in have && SharedLinks.canShare(it) &&
            (query.isBlank() || it.title.contains(query.trim(), true) || it.domain.contains(query.trim(), true))
    }
    BackHandler(onBack = onDone)
    Page(
        stringResource(R.string.coll_add_links), onDone,
        top = { SearchField(query, { query = it }, stringResource(R.string.coll_search), Modifier.padding(vertical = Spacing.xs)) },
        bottom = {
            PrimaryButton(
                stringResource(R.string.coll_add_some, ticked.size),
                { work { services.profiles.addLinks(id, ticked); onDone() } },
                Modifier.block(), enabled = ticked.isNotEmpty() && !work.busy,
            )
        },
    ) {
        if (work.failed) item { Note(stringResource(R.string.coll_failed), error = true) }
        if (offered.isEmpty()) item { Note(stringResource(R.string.coll_add_none)) }
        items(offered, key = { it.id }) { link ->
            CheckRow(link.title, link.id in ticked, { ticked = if (it) ticked + link.id else ticked - link.id }, second = link.domain)
        }
    }
}

/**
 * A received collection or a file preview. Read only. Without PICTURES_AT_ONCE no picture is asked for until the person
 * taps "Load pictures", because the request would tell the sender that the file was opened.
 */
@Composable
private fun Received(
    services: AppServices,
    nav: AppNavigator,
    source: FolderSource,
    info: SourceInfo,
    load: Load<List<LinkItem>>,
    path: String?,
    onPath: (String?) -> Unit,
) {
    val preview = source.ref is FolderSourceRef.ImportPreview
    var pictures by remember { mutableStateOf(SourceAbility.PICTURES_AT_ONCE in source.abilities) }
    var ticked by rememberSaveable(stateSaver = ids) { mutableStateOf(emptySet()) }
    var asking by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<CopyResult?>(null) }
    var toCollection by remember { mutableStateOf<Set<Long>?>(null) }
    var sharing by remember { mutableStateOf<LinkItem?>(null) }
    val work = rememberWork()
    val links = (load as? Load.Ready)?.value.orEmpty()

    fun copy(folder: String?) = work {
        val chosen = ticked.ifEmpty { links.mapTo(HashSet()) { it.id } }
        result = services.pipeline.copyIntoLibrary(source, chosen, folder)
        ticked = emptySet()
    }

    val date = info.date?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) }
    val from = info.fromName.orEmpty()
    val line = if (date == null) stringResource(R.string.coll_from_only, from) else stringResource(R.string.coll_by, from, date)
    val loader = LocalLinkImageLoader.current.takeIf { pictures }

    CompositionLocalProvider(LocalLinkImageLoader provides loader) {
        Page(
            info.title, nav::back,
            actions = {
                if (SourceAbility.SHARE in source.abilities) {
                    IconTouch(StashistaIcons.Share, stringResource(R.string.coll_share), { nav.openShare(source.ref) })
                }
            },
            bottom = {
                if (links.isNotEmpty()) {
                    PrimaryButton(
                        if (ticked.isEmpty()) stringResource(R.string.coll_copy_all)
                        else stringResource(R.string.coll_copy_some, ticked.size),
                        { asking = true }, Modifier.block(), enabled = !work.busy,
                    )
                }
            },
        ) {
            if (load !is Load.Ready) {
                item { LoadContent(load, {}, stringResource(R.string.coll_failed), { false }, {}) {} }
                return@Page
            }
            item { Note(stringResource(if (preview) R.string.coll_not_saved else R.string.coll_read_only)) }
            item { Header(line, info.about, path, links, onPath) }
            if (!pictures && links.any { it.imageUrl != null }) {
                item {
                    Column(Modifier.block()) {
                        OutlineButton(stringResource(R.string.coll_load_pictures), { pictures = true }, small = true)
                        Note(stringResource(R.string.coll_load_pictures_note), Modifier.padding(top = Spacing.xs), padded = false)
                    }
                }
            }
            if (work.failed) item { Note(stringResource(R.string.coll_failed), error = true) }
            items(links, key = { it.id }) { link ->
                // The real host, never a site name the sender could choose.
                val host = UrlSafety.parse(link.url)?.displayHost ?: link.domain
                val tick = stringResource(R.string.coll_tick, link.title)
                RowBox(Modifier.block()) {
                    Row(
                        Modifier.fillMaxWidth().padding(end = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                    ) {
                        Checkbox(
                            link.id in ticked, { ticked = if (it) ticked + link.id else ticked - link.id },
                            Modifier.semantics { contentDescription = tick },
                        )
                        if (pictures && link.imageUrl != null) {
                            LinkImage(link.imageUrl, host, Modifier.size(Spacing.touchTarget).clip(StashistaTheme.shapes.tile))
                        }
                        TwoLines(
                            link.title.ifBlank { host },
                            listOfNotNull(host, link.price).joinToString(" · "),
                            Modifier.weight(1f),
                        ) { work { services.opener.openItem(link) } }
                        if (SourceAbility.SHARE in source.abilities) {
                            IconTouch(StashistaIcons.Share, stringResource(R.string.coll_share_link, link.title), { sharing = link })
                        }
                    }
                }
            }
        }
    }

    if (asking) {
        AppSheet(stringResource(R.string.coll_copy_where), { asking = false }) {
            SheetChoice(stringResource(R.string.coll_copy_sort), { asking = false; copy(null) })
            SheetChoice(stringResource(R.string.coll_copy_choose), { asking = false; choosing = true }, icon = StashistaIcons.Folder)
            Note(stringResource(R.string.coll_copy_note), Modifier.padding(Spacing.m), padded = false)
        }
    }
    if (choosing) {
        val folders = remember { services.folders.observeAll() }.collectAsStateWithLifecycle(emptyList()).value
        FolderPickerDialog(
            folders.map { it.path }, multi = false, mainFolder = null,
            onCreate = {}, // the save creates it
            onDismiss = { choosing = false },
            onDone = { choosing = false; copy(it.first()) },
        )
    }
    result?.let { done ->
        AppSheet(stringResource(R.string.coll_copied_title), { result = null }) {
            Note(stringResource(R.string.coll_copied, done.added, done.alreadySaved), announce = true)
            Column(Modifier.fillMaxWidth().padding(top = Spacing.m), Arrangement.spacedBy(Spacing.s)) {
                PrimaryButton(stringResource(R.string.coll_done), { result = null }, Modifier.fillMaxWidth())
                if (done.linkIds.isNotEmpty()) {
                    OutlineButton(
                        stringResource(R.string.coll_to_collection),
                        { toCollection = done.linkIds.toSet(); result = null }, Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
    toCollection?.let { AddToProfileSheet(it, { nav.editProfile() }, { toCollection = null }) }
    sharing?.let { ShareLinkSheet(it, { sharing = null }) }
}
