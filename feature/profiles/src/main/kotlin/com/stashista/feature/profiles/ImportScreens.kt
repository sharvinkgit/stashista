package com.stashista.feature.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.Decoded
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.ImportError
import com.stashista.core.model.Outcome
import com.stashista.core.model.SaveRequest
import com.stashista.core.model.SaveResult
import com.stashista.core.model.SaveSource
import com.stashista.core.model.SavedProfile
import com.stashista.core.model.StagedImport
import com.stashista.core.model.TextSafety
import com.stashista.core.model.UrlSafety
import com.stashista.core.ui.FolderPickerDialog
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.StateMessage
import com.stashista.core.ui.text
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.stashista.core.ui.R as CoreR

/** Submits the received link once; a second tap does nothing. */
internal class ImportLinkViewModel(private val services: AppServices) : ViewModel() {
    private val mutable = MutableStateFlow<SaveResult?>(null)
    val result = mutable.asStateFlow()
    private var sent = false

    fun save(url: String, title: String, folder: String?) {
        if (sent) return
        sent = true
        viewModelScope.launch {
            mutable.value = services.pipeline.submit(SaveRequest(url, SaveSource.RECEIVED_LINK, title.ifBlank { null }, folder))
        }
    }
}

/** A received link. Only its text is shown: nothing is fetched before Save. */
@Composable
internal fun ImportLinkScreen(services: AppServices, nav: AppNavigator, payload: String) {
    val vm: ImportLinkViewModel = viewModel(factory = viewModelFactory { initializer { ImportLinkViewModel(services) } })
    val decoded = remember(payload) { services.linkCodec.decode(payload) }
    val result = vm.result.collectAsStateWithLifecycle().value
    val folders = remember { services.folders.observeAll() }.collectAsStateWithLifecycle(null).value
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var choosing by remember { mutableStateOf(false) }

    Page(stringResource(R.string.import_title), nav::back) {
        if (decoded !is Decoded.Ok) {
            val error = (decoded as Decoded.Failed).error
            item { StateMessage(stringResource(R.string.import_bad_title), error.text(), announce = true) }
            return@Page
        }
        val link = decoded.value
        if (result != null) {
            val body = when (result) {
                SaveResult.Queued -> R.string.import_queued_body
                is SaveResult.Saved -> R.string.import_added_body
                is SaveResult.AlreadySaved -> R.string.import_already
                SaveResult.AlreadyWaiting -> R.string.import_waiting
                SaveResult.NotALink, is SaveResult.Failed -> R.string.import_failed
            }
            val added = result == SaveResult.Queued || result is SaveResult.Saved
            item {
                StateMessage(
                    stringResource(if (added) R.string.import_added else R.string.import_title), stringResource(body),
                    actionLabel = stringResource(R.string.coll_done), onAction = nav::back, announce = true,
                )
            }
            return@Page
        }
        val host = UrlSafety.parse(link.url)?.displayHost
        if (host == null) {
            item { StateMessage(stringResource(R.string.import_bad_title), ImportError.BAD_ADDRESS.text(), announce = true) }
            return@Page
        }
        val title = TextSafety.clean(link.title, 300)
        val wanted = link.folders.firstOrNull { it.isNotBlank() }?.let { TextSafety.clean(it, 200) }
        val existing = wanted?.let { w -> folders.orEmpty().firstOrNull { it.path.equals(w, true) }?.path }
        val target = chosen ?: existing
        val missing = wanted != null && folders != null && existing == null

        item {
            Text(host, Modifier.block(), style = MaterialTheme.typography.headlineSmall, color = StashistaTheme.colors.text)
        }
        if (title.isNotBlank()) {
            item { Text(title, Modifier.block(), style = MaterialTheme.typography.bodyLarge, color = StashistaTheme.colors.text) }
        }
        item { Note(stringResource(R.string.import_unchecked, stringResource(CoreR.string.app_name))) }
        target?.let { item { Note(stringResource(R.string.import_folder, it), announce = true) } }
        item {
            Column(Modifier.block().padding(top = Spacing.m), Arrangement.spacedBy(Spacing.s)) {
                if (missing && target != wanted) {
                    OutlineButton(stringResource(R.string.import_create, wanted!!), { chosen = wanted }, Modifier.fillMaxWidth())
                }
                OutlineButton(stringResource(R.string.import_choose), { choosing = true }, Modifier.fillMaxWidth())
                // With a folder the person does not have, they say where it goes before it is saved.
                PrimaryButton(
                    stringResource(R.string.import_save), { vm.save(link.url, title, target) }, Modifier.fillMaxWidth(),
                    enabled = folders != null && (wanted == null || target != null),
                )
                OutlineButton(stringResource(R.string.import_cancel), nav::back, Modifier.fillMaxWidth())
            }
        }
    }
    if (choosing) {
        FolderPickerDialog(
            folders.orEmpty().map { it.path }, multi = false, mainFolder = null,
            onCreate = {}, // the save creates it
            onDismiss = { choosing = false },
            onDone = { choosing = false; chosen = it.first() },
        )
    }
}

internal sealed interface FileState {
    data object Reading : FileState
    data object Gone : FileState
    data class Failed(val error: ImportError) : FileState
    data class Ready(val staged: StagedImport, val working: Boolean = false, val saveFailed: Boolean = false) : FileState
    data class Added(val profile: SavedProfile) : FileState
}

internal class ImportFileViewModel(
    private val services: AppServices,
    source: String,
    saved: SavedStateHandle,
    private val cache: () -> File, // a function: asking Android for the folder touches the disk
) : ViewModel() {
    private val mutable = MutableStateFlow<FileState>(FileState.Reading)
    val state = mutable.asStateFlow()

    init {
        val token = saved.get<String>("token")
        if (token != null) {
            mutable.value = services.imports.find(token)?.let { FileState.Ready(it) } ?: FileState.Gone
        } else {
            viewModelScope.launch {
                mutable.value = when (val opened = services.imports.open(source)) {
                    is Decoded.Ok -> FileState.Ready(opened.value).also { saved["token"] = opened.value.token }
                    is Decoded.Failed -> FileState.Failed(opened.error)
                }
            }
        }
    }

    fun save() {
        val ready = mutable.value as? FileState.Ready ?: return
        if (ready.working) return
        mutable.value = ready.copy(working = true, saveFailed = false)
        viewModelScope.launch {
            val result = try {
                services.profiles.saveSnapshot(ready.staged)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (result !is Outcome.Ok) {
                mutable.value = ready.copy(saveFailed = true)
                return@launch
            }
            keepPhoto(result.value.id, ready.staged)
            ready.staged.discard()
            mutable.value = FileState.Added(result.value)
        }
    }

    /** The sender's bytes are never kept or shown: only what PhotoSanitizer makes of them. A bad picture is left out. */
    private suspend fun keepPhoto(id: Long, staged: StagedImport) {
        val bytes = staged.profile.photoJpeg ?: return
        var file: File? = null
        try {
            val temp = withContext(Dispatchers.IO) {
                File.createTempFile("received", ".jpg", cache()).also { file = it; it.writeBytes(bytes) }
            }
            val cleaned = services.photos.clean(temp.absolutePath)
            if (cleaned is Outcome.Ok) services.profiles.setSavedPhoto(id, cleaned.value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // the collection is saved; only its picture is missing
        } finally {
            file?.delete()
        }
    }

    fun discard(then: () -> Unit) {
        val ready = mutable.value as? FileState.Ready ?: return
        if (ready.working) return
        viewModelScope.launch {
            ready.staged.discard()
            then()
        }
    }
}

/** A received file: what it holds, then Save or Discard. Nothing enters the library here. */
@Composable
internal fun ImportFileScreen(services: AppServices, nav: AppNavigator, source: String, key: String? = null) {
    val context = LocalContext.current.applicationContext
    val vm: ImportFileViewModel = viewModel(
        key = key,
        factory = viewModelFactory { initializer { ImportFileViewModel(services, source, createSavedStateHandle(), { context.cacheDir }) } },
    )
    val state = vm.state.collectAsStateWithLifecycle().value

    Page(stringResource(R.string.file_title), nav::back) {
        when (state) {
            FileState.Reading -> item { Note(stringResource(R.string.file_reading), announce = true) }
            FileState.Gone -> item { StateMessage(stringResource(R.string.import_bad_title), stringResource(R.string.file_gone), announce = true) }
            is FileState.Failed -> item {
                StateMessage(stringResource(R.string.import_bad_title), state.error.text(forFile = true), announce = true)
            }
            is FileState.Added -> {
                item {
                    StateMessage(
                        stringResource(R.string.import_added), stringResource(R.string.file_added_body, state.profile.title),
                        actionLabel = stringResource(R.string.coll_done), onAction = nav::back, announce = true,
                    )
                }
                item {
                    OutlineButton(
                        stringResource(R.string.file_open), { nav.openFolders(FolderSourceRef.SavedProfile(state.profile.id)) },
                        Modifier.block(),
                    )
                }
            }
            is FileState.Ready -> {
                val staged = state.staged
                val profile = staged.profile
                val owner = TextSafety.clean(profile.owner, 20)
                val name = profile.name?.let { TextSafety.clean(it, 60) }.orEmpty()
                val about = profile.about?.let { TextSafety.clean(it, 300) }.orEmpty()
                item {
                    Text(
                        if (profile.library) stringResource(R.string.file_library, owner) else name,
                        Modifier.block(), style = MaterialTheme.typography.headlineSmall, color = StashistaTheme.colors.text,
                    )
                }
                item { Note(stringResource(R.string.coll_from_only, owner)) }
                if (about.isNotBlank() && !profile.library) {
                    item { Text(about, Modifier.block(), style = MaterialTheme.typography.bodyMedium, color = StashistaTheme.colors.text) }
                }
                item {
                    Note(
                        stringResource(
                            R.string.file_contains,
                            pluralStringResource(R.plurals.coll_links, staged.linkCount, staged.linkCount),
                            pluralStringResource(R.plurals.coll_folders, staged.folderCount, staged.folderCount),
                        ),
                    )
                }
                if (staged.skipped > 0) item { Note(pluralStringResource(R.plurals.file_skipped, staged.skipped, staged.skipped)) }
                if (profile.photoJpeg != null) item { Note(stringResource(R.string.file_picture)) }
                if (state.saveFailed) item { Note(stringResource(R.string.coll_failed), error = true) }
                item {
                    // The same title the repository gives; it adds the date when the title is taken.
                    val title = if (profile.library) "$owner library" else "$owner $name".trim()
                    Column(Modifier.block().padding(top = Spacing.m), Arrangement.spacedBy(Spacing.s)) {
                        PrimaryButton(stringResource(R.string.file_save, title), vm::save, Modifier.fillMaxWidth(), !state.working)
                        OutlineButton(
                            stringResource(R.string.file_look), { nav.openFolders(FolderSourceRef.ImportPreview(staged.token)) },
                            Modifier.fillMaxWidth(), !state.working,
                        )
                        OutlineButton(stringResource(R.string.file_discard), { vm.discard(nav::back) }, Modifier.fillMaxWidth(), !state.working)
                    }
                }
            }
        }
    }
}
