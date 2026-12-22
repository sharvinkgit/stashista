package com.stashista.feature.add

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.Sizes
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.ui.shell.PlainSheet
import com.stashista.core.ui.shell.ToastMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Add sheet over any page. :app composes it while it is open, outside the NavHost, so that what was typed stays
 * until the app closes. [text] is from `AppNavigator.openAdd`.
 */
@Composable
fun AddSheet(services: AppServices, nav: AppNavigator, text: String?, onClose: () -> Unit) {
    val vm: AddViewModel = viewModel(factory = viewModelFactory { initializer { AddViewModel(services, createSavedStateHandle()) } })
    LaunchedEffect(text) { vm.open(text) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var toast by remember { mutableStateOf<ToastMessage?>(null) }
    val nothing = stringResource(R.string.add_nothing_copied)
    val note = vm.note?.let { stringResource(if (it == Note.NOT_SAVED) R.string.add_not_saved else R.string.add_undo_failed) }
    LaunchedEffect(note) {
        if (note != null) {
            toast = ToastMessage(note)
            vm.note = null
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { vm.file(uri.toString(), withContext(Dispatchers.IO) { displayName(context, uri) }) }
    }

    fun close() {
        vm.close()
        onClose()
    }
    val actions = AddActions(
        close = ::close,
        type = vm::type,
        paste = {
            // Read on this tap only. `text` alone: turning a clip into text may read another app's files.
            val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
            val copied = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.take(MAX_PASTE + 1)?.toString()?.trim()
            if (copied.isNullOrEmpty()) toast = ToastMessage(nothing) else vm.type(copied)
        },
        chooseType = { if (it == Type.FILE) picker.launch(arrayOf("*/*")) else vm.chooseType(it) },
        changeType = vm::changeType,
        howToShare = {
            close()
            nav.openHowToSave()
        },
        field = vm::edit,
        leaveOut = vm::leaveOut,
        toggleTag = vm::toggleTag,
        addTag = vm::addTag,
        save = vm::save,
        seeIt = { shelf, id ->
            close()
            nav.openShelf(shelf, null, id)
        },
        another = vm::another,
        undo = vm::undo,
    )
    PlainSheet(::close, maxHeight = Sizes.ADD_SHEET_HEIGHT) {
        AddPanel(vm.form, vm.landed, vm.peeking, vm.saving || vm.reading, actions, toast) { toast = null }
    }
}

/** Name and tags of a saved item; for a number, email or place also that. [id] is from `AppNavigator.editItem`. */
@Composable
fun EditSheet(services: AppServices, id: Long, onClose: () -> Unit) {
    val vm: EditViewModel = viewModel(factory = viewModelFactory { initializer { EditViewModel(services, createSavedStateHandle()) } })
    LaunchedEffect(id) { vm.open(id) }
    fun close() {
        vm.close()
        onClose()
    }
    val form = vm.form?.takeIf { it.id == id }
    LaunchedEffect(form?.saved) { if (form?.saved == true) close() }
    PlainSheet(::close, maxHeight = Sizes.ADD_SHEET_HEIGHT) {
        EditPanel(form, vm.gone, ::close, vm::edit, vm::toggleTag, vm::addTag, vm::save)
    }
}

/** The file's name as the picker knows it, or "". */
private fun displayName(context: Context, uri: Uri): String = try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }.orEmpty()
} catch (e: Exception) {
    "" // the provider belongs to another app
}
