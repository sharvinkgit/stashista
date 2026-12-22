package com.stashista.feature.profiles

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.Load
import com.stashista.core.model.Outcome
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.asLoad
import com.stashista.core.ui.avatar.UserAvatar
import com.stashista.core.ui.failureText
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.AppTextField
import com.stashista.core.ui.shell.IconTouch
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.RowBox
import com.stashista.core.ui.shell.SheetChoice
import com.stashista.core.ui.shell.StateMessage
import kotlinx.coroutines.flow.map

private const val MAX_COLLECTIONS = 3
private const val MAX_NAME = 60
private const val MAX_ABOUT = 300

private data class Entry(val ref: FolderSourceRef, val title: String, val second: String, val photo: String?)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CollectionsScreen(services: AppServices, nav: AppNavigator, saved: Boolean) {
    val resources = LocalResources.current
    val load = remember(saved, resources) {
        val entries = if (saved) {
            services.profiles.observeSaved().map { list ->
                list.map {
                    val links = resources.getQuantityString(R.plurals.coll_links, it.linkCount, it.linkCount)
                    val from = resources.getString(R.string.coll_from, it.ownerName, shownDate(it.sharedOn))
                    Entry(FolderSourceRef.SavedProfile(it.id), it.title, "$from · $links", it.photoFile)
                }
            }
        } else {
            services.profiles.observeMine().map { list ->
                list.map {
                    val links = resources.getQuantityString(R.plurals.coll_links, it.linkCount, it.linkCount)
                    Entry(FolderSourceRef.MyProfile(it.id), it.name, links, it.photoFile)
                }
            }
        }
        entries.asLoad()
    }.collectAsStateWithLifecycle(Load.Loading).value
    val work = rememberWork()
    var options by remember { mutableStateOf<Entry?>(null) }
    var asking by remember { mutableStateOf<Entry?>(null) }

    // SECURITY_PLAN 9.2: a chat app may send the file with another type, so it can also be opened from here.
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var picks by rememberSaveable { mutableStateOf(0) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            picks++
            picked = uri.toString()
        }
    }
    picked?.let { source ->
        BackHandler { picked = null }
        val here = object : AppNavigator by nav {
            override fun back() {
                picked = null
            }
        }
        ImportFileScreen(services, here, source, key = "picked $picks")
        return
    }

    val entries = (load as? Load.Ready)?.value
    Page(
        stringResource(if (saved) R.string.coll_received else R.string.coll_mine),
        nav::back,
        bottom = {
            if (!saved && entries != null && entries.size < MAX_COLLECTIONS) {
                PrimaryButton(stringResource(R.string.coll_new), { nav.editProfile(null) }, Modifier.block(), icon = StashistaIcons.Add)
            }
        },
    ) {
        if (work.failed) item { Note(stringResource(R.string.coll_failed), error = true) }
        if (saved) item {
            OutlineButton(stringResource(R.string.coll_import_file), { pick.launch(arrayOf("*/*")) }, Modifier.block())
        }
        if (entries == null) {
            item { LoadContent(load, {}, stringResource(R.string.coll_failed), { false }, {}) {} }
        } else if (entries.isEmpty()) {
            item {
                StateMessage(
                    stringResource(if (saved) R.string.coll_received_none_title else R.string.coll_none_title),
                    stringResource(if (saved) R.string.coll_received_none_body else R.string.coll_none_body),
                )
            }
        } else {
            items(entries, key = { it.ref.toString() }) { entry ->
                RowBox(Modifier.block()) {
                    Row(
                        Modifier.fillMaxWidth()
                            .combinedClickable(
                                role = Role.Button,
                                onLongClickLabel = stringResource(R.string.coll_options, entry.title),
                                onLongClick = { options = entry },
                                onClick = { nav.openFolders(entry.ref) },
                            )
                            .padding(start = Spacing.m),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                    ) {
                        UserAvatar(entry.photo, null, entry.title, Spacing.touchTarget)
                        TwoLines(entry.title, entry.second, Modifier.weight(1f))
                        IconTouch(StashistaIcons.More, stringResource(R.string.coll_options, entry.title), { options = entry })
                    }
                }
            }
        }
    }

    options?.let { entry ->
        AppSheet(entry.title, { options = null }) {
            SheetChoice(stringResource(R.string.coll_share), { options = null; nav.openShare(entry.ref) }, icon = StashistaIcons.Share)
            val ref = entry.ref
            if (ref is FolderSourceRef.MyProfile) {
                SheetChoice(stringResource(R.string.coll_edit_action), { options = null; nav.editProfile(ref.id) }, icon = StashistaIcons.Tag)
            }
            SheetChoice(stringResource(R.string.coll_delete), { options = null; asking = entry }, icon = StashistaIcons.Delete, danger = true)
        }
    }
    asking?.let { entry ->
        AppSheet(stringResource(R.string.coll_delete_title), { asking = null }) {
            Text(
                stringResource(if (saved) R.string.coll_delete_received else R.string.coll_delete_mine, entry.title),
                style = MaterialTheme.typography.bodyMedium, color = StashistaTheme.colors.text2,
            )
            Column(Modifier.fillMaxWidth().padding(top = Spacing.m), Arrangement.spacedBy(Spacing.s)) {
                PrimaryButton(stringResource(R.string.coll_keep), { asking = null }, Modifier.fillMaxWidth())
                OutlineButton(
                    stringResource(R.string.coll_delete),
                    {
                        asking = null
                        work {
                            when (val ref = entry.ref) {
                                is FolderSourceRef.MyProfile -> services.profiles.delete(ref.id)
                                is FolderSourceRef.SavedProfile -> services.profiles.deleteSaved(ref.id)
                                else -> Unit
                            }
                        }
                    },
                    Modifier.fillMaxWidth(), danger = true,
                )
            }
        }
    }
}

/** Name, about and picture of one of my collections. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditCollectionScreen(services: AppServices, nav: AppNavigator, id: Long?) {
    val work = rememberWork()
    var loaded by rememberSaveable { mutableStateOf(id == null) }
    var name by rememberSaveable { mutableStateOf("") }
    var about by rememberSaveable { mutableStateOf("") }
    // shortcut: a picture chosen and then not saved stays in the photo folder; the feature cannot delete there.
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<Failure?>(null) }

    LaunchedEffect(id) {
        if (!loaded && id != null) {
            val mine = services.profiles.mine(id)
            if (mine == null) nav.back() else {
                name = mine.name
                about = mine.about
                photo = mine.photoFile
                loaded = true
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) work {
            when (val cleaned = services.photos.clean(uri.toString())) {
                is Outcome.Ok -> { photo = cleaned.value; problem = null }
                is Outcome.Failed -> problem = cleaned.reason
            }
        }
    }

    Page(stringResource(if (id == null) R.string.coll_new else R.string.coll_edit), nav::back) {
        if (!loaded) return@Page
        item {
            Column(Modifier.block(), horizontalAlignment = Alignment.CenterHorizontally) {
                UserAvatar(photo, null, name, Spacing.touchTarget * 2)
                FlowRow(
                    Modifier.padding(top = Spacing.m),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    OutlineButton(
                        stringResource(R.string.coll_picture_choose),
                        { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        enabled = !work.busy, small = true,
                    )
                    if (photo != null) {
                        OutlineButton(stringResource(R.string.coll_picture_remove), { photo = null }, enabled = !work.busy, small = true)
                    }
                }
            }
        }
        item { AppTextField(name, { name = it.take(MAX_NAME) }, Modifier.block(), label = stringResource(R.string.coll_name)) }
        item {
            AppTextField(about, { about = it.take(MAX_ABOUT) }, Modifier.block(), label = stringResource(R.string.coll_about), singleLine = false)
        }
        problem?.let { item { Note(failureText(it), error = true) } }
        if (work.failed) item { Note(stringResource(R.string.coll_failed), error = true) }
        item {
            PrimaryButton(
                stringResource(R.string.coll_save),
                {
                    work {
                        val result = if (id == null) services.profiles.create(name, about, photo)
                        else services.profiles.update(id, name, about, photo)
                        when (result) {
                            is Outcome.Ok<*> -> nav.back()
                            is Outcome.Failed -> problem = result.reason
                        }
                    }
                },
                Modifier.block().padding(top = Spacing.m), enabled = !work.busy && name.isNotBlank(),
            )
        }
    }
}
