package com.stashista.feature.settings

import java.util.Locale
import java.text.SimpleDateFormat
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.stashista.core.designsystem.Spacing
import com.stashista.core.model.AppServices
import com.stashista.core.model.BackupError
import com.stashista.core.model.BackupPassword
import com.stashista.core.model.BackupResult
import com.stashista.core.model.DataCounts
import com.stashista.core.ui.SecureWindow
import com.stashista.core.ui.shell.AppTextField
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.RowBox
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import com.stashista.core.ui.R as UiR

internal data class BackupUi(
    val busy: Int? = null, // the sentence shown while working
    val token: String? = null, // a checked copy, waiting for its password or for "Add to this phone"
    val preview: DataCounts? = null,
    val saved: DataCounts? = null,
    val added: DataCounts? = null,
    val error: BackupError? = null,
)

/** Keeps the running work across a rotation. Passwords are held in memory only, never in saved state. */
internal class BackupViewModel(private val services: AppServices) : ViewModel() {
    val ui = MutableStateFlow(BackupUi())
    private var held: CharArray? = null // while the file picker is open

    fun hold(password: CharArray?) {
        held?.fill(' ')
        held = password
    }

    /** [target] null = the picker was closed. */
    fun export(target: String?) {
        val password = held
        if (target == null || password == null) return hold(null)
        held = null
        work(R.string.backup_saving) {
            try {
                when (val r = services.backup.export(target, password)) {
                    is BackupResult.Ok -> BackupUi(saved = r.value)
                    is BackupResult.Failed -> BackupUi(error = r.error)
                }
            } finally {
                password.fill(' ')
            }
        }
    }

    fun choose(source: String?) {
        if (source == null) return
        work(R.string.restore_checking) {
            when (val r = services.backup.check(source)) {
                is BackupResult.Ok -> BackupUi(token = r.value)
                is BackupResult.Failed -> BackupUi(error = r.error)
            }
        }
    }

    fun preview(password: CharArray) {
        val token = ui.value.token ?: return
        work(R.string.restore_opening) {
            try {
                when (val r = services.backup.preview(token, password)) {
                    is BackupResult.Ok -> BackupUi(token = token, preview = r.value)
                    is BackupResult.Failed ->
                        if (r.error == BackupError.WRONG_PASSWORD) BackupUi(token = token, error = r.error) else drop(token, r.error)
                }
            } finally {
                password.fill(' ')
            }
        }
    }

    fun import() {
        val token = ui.value.token ?: return
        work(R.string.restore_adding) {
            when (val r = services.backup.import(token)) {
                is BackupResult.Ok -> BackupUi(added = r.value)
                is BackupResult.Failed -> drop(token, r.error)
            }
        }
    }

    /** The person left the page. Not while working. */
    fun leave() {
        if (ui.value.busy != null) return
        hold(null)
        ui.value.token?.let { viewModelScope.launch { services.backup.discard(it) } }
        ui.value = BackupUi()
    }

    override fun onCleared() {
        hold(null)
        // viewModelScope is already cancelled here.
        ui.value.token?.let { CoroutineScope(Dispatchers.Default).launch { services.backup.discard(it) } }
    }

    private suspend fun drop(token: String, error: BackupError): BackupUi {
        services.backup.discard(token)
        return BackupUi(error = error)
    }

    private fun work(sentence: Int, block: suspend () -> BackupUi) {
        if (ui.value.busy != null) return // a second tap
        ui.value = ui.value.copy(busy = sentence, error = null)
        viewModelScope.launch {
            ui.value = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                BackupUi(error = BackupError.STORAGE)
            }
        }
    }
}

@Composable
internal fun lastCopyText(at: Long?): String =
    if (at == null) stringResource(R.string.backup_none) else DateFormat.getMediumDateFormat(LocalContext.current).format(Date(at))

@Composable
internal fun BackupPage(vm: BackupViewModel, lastBackupAt: Long?, onBack: () -> Unit) {
    val ui = vm.ui.collectAsStateWithLifecycle().value
    val leave = { if (ui.busy == null) { vm.leave(); onBack() } }
    BackHandler(onBack = leave)
    SecureWindow()
    // L11: the day is in the name, so copies do not overwrite each other.
    val day = remember { SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) }
    val name = stringResource(R.string.backup_file, stringResource(UiR.string.app_name), day)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        vm.export(it?.toString())
    }
    SettingsPage(stringResource(R.string.backup_title), leave) {
        Warning()
        Note(stringResource(R.string.backup_last, lastCopyText(lastBackupAt)))
        when {
            ui.busy != null -> Working(ui.busy)
            ui.saved != null -> {
                Result(R.string.backup_saved)
                Counts(ui.saved)
                Wide(R.string.settings_done, onClick = leave)
            }
            else -> {
                ui.error?.let { Note(errorText(it, saving = true), error = true) }
                var first by remember { mutableStateOf("") }
                var second by remember { mutableStateOf("") }
                val weak = BackupPassword.isWeak(first.toCharArray())
                PasswordField(
                    first, { first = it }, R.string.backup_password,
                    error = if (first.isNotEmpty() && weak) stringResource(R.string.backup_weak, BackupPassword.MIN_LENGTH) else null,
                )
                if (!weak) Note(stringResource(R.string.backup_strong))
                PasswordField(
                    second, { second = it }, R.string.backup_password_again,
                    error = if (second.isNotEmpty() && second != first) stringResource(R.string.backup_mismatch) else null,
                )
                Wide(R.string.backup_choose, enabled = !weak && first == second) {
                    vm.hold(first.toCharArray())
                    pick.launch(name)
                }
            }
        }
    }
}

@Composable
internal fun RestorePage(vm: BackupViewModel, onBack: () -> Unit) {
    val ui = vm.ui.collectAsStateWithLifecycle().value
    val leave = { if (ui.busy == null) { vm.leave(); onBack() } }
    BackHandler(onBack = leave)
    SecureWindow()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.choose(it?.toString()) }
    SettingsPage(stringResource(R.string.restore_title), leave) {
        Note(stringResource(R.string.restore_hint))
        when {
            ui.busy != null -> Working(ui.busy)
            ui.added != null -> {
                Result(R.string.restore_added)
                Counts(ui.added)
                Wide(R.string.settings_done, onClick = leave)
            }
            ui.preview != null -> {
                Result(R.string.restore_will_add)
                Counts(ui.preview)
                Note(stringResource(R.string.restore_keeps))
                Wide(R.string.restore_add, onClick = vm::import)
                OutlineButton(stringResource(R.string.personal_cancel), leave, Modifier.fillMaxWidth().padding(top = Spacing.s))
            }
            ui.token != null -> {
                ui.error?.let { Note(errorText(it), error = true) }
                var typed by remember { mutableStateOf("") }
                PasswordField(typed, { typed = it }, R.string.backup_password)
                Wide(R.string.restore_open, enabled = typed.isNotEmpty()) { vm.preview(typed.toCharArray()) }
            }
            else -> {
                ui.error?.let { Note(errorText(it), error = true) }
                Wide(R.string.restore_choose) { pick.launch(arrayOf("*/*")) }
            }
        }
    }
}

/** Said before the person relies on a copy (SECURITY_PLAN 5.3). */
@Composable
private fun Warning() {
    RowBox(Modifier.padding(top = Spacing.s)) { Note(stringResource(R.string.backup_warning)) }
}

@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, label: Int, error: String? = null) {
    AppTextField(
        value, onChange, Modifier.padding(top = Spacing.m), label = stringResource(label), error = error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        visualTransformation = PasswordVisualTransformation(),
    )
}

@Composable
internal fun Wide(label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    PrimaryButton(stringResource(label), onClick, Modifier.fillMaxWidth().padding(top = Spacing.m), enabled = enabled)
}

@Composable
internal fun Working(sentence: Int) {
    Note(stringResource(sentence), Modifier.padding(top = Spacing.m).semantics { liveRegion = LiveRegionMode.Polite })
    LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = Spacing.m))
}

@Composable
internal fun Result(sentence: Int) {
    Note(stringResource(sentence), Modifier.padding(top = Spacing.m).semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun Counts(counts: DataCounts) {
    val lines = listOf(
        R.plurals.count_links to counts.links, R.plurals.count_folders to counts.folders,
        R.plurals.count_collections to counts.profiles, R.plurals.count_received to counts.savedProfiles,
        R.plurals.count_details to counts.personalDetails, R.plurals.count_keys to counts.apiKeys,
        R.plurals.count_history to counts.history, R.plurals.count_waiting to counts.waiting,
    ).filter { it.second > 0 }
    if (lines.isEmpty()) Note(stringResource(R.string.count_nothing))
    lines.forEach { (plural, n) -> Note(pluralStringResource(plural, n, n)) }
}

@Composable
private fun errorText(error: BackupError, saving: Boolean = false): String = when (error) {
    BackupError.NOT_A_BACKUP -> stringResource(R.string.backup_error_not, stringResource(UiR.string.app_name))
    BackupError.NEWER_VERSION -> stringResource(R.string.backup_error_newer)
    BackupError.DAMAGED -> stringResource(R.string.backup_error_damaged)
    BackupError.OTHER_PHONE -> stringResource(R.string.backup_error_phone)
    BackupError.WRONG_PASSWORD -> stringResource(R.string.backup_error_password)
    BackupError.WEAK_PASSWORD -> stringResource(R.string.backup_weak, BackupPassword.MIN_LENGTH)
    BackupError.NO_DEVICE_ID -> stringResource(R.string.backup_error_device)
    BackupError.TOO_LARGE -> stringResource(R.string.backup_error_large)
    BackupError.STORAGE -> stringResource(if (saving) R.string.backup_error_save else R.string.backup_error_read)
}
