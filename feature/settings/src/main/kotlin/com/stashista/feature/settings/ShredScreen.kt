package com.stashista.feature.settings

import android.app.Activity
import android.app.KeyguardManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppServices
import com.stashista.core.model.ShredPart
import com.stashista.core.model.ShredResult
import com.stashista.core.ui.shell.AppTextField
import com.stashista.core.ui.shell.BoxDivider
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.RowBox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal data class ShredUi(val busy: Boolean = false, val result: ShredResult? = null)

internal class ShredViewModel(private val services: AppServices, start: ShredUi = ShredUi()) : ViewModel() {
    val ui = MutableStateFlow(start)

    fun delete(parts: Set<ShredPart>) {
        if (ui.value.busy || parts.isEmpty()) return
        ui.value = ShredUi(busy = true)
        viewModelScope.launch {
            val result = try {
                if (parts.size == ShredPart.entries.size) services.shred.shredEverything() else services.shred.shred(parts)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ShredResult.Incomplete(parts)
            }
            ui.value = ShredUi(result = result)
        }
    }

    fun leave() {
        if (!ui.value.busy) ui.value = ShredUi()
    }
}

private fun nameOf(part: ShredPart) = when (part) {
    ShredPart.LINKS -> R.string.shred_links to R.string.shred_links_what
    ShredPart.PROFILES -> R.string.shred_collections to R.string.shred_collections_what
    ShredPart.API_KEYS -> R.string.shred_keys to R.string.shred_keys_what
    ShredPart.PERSONAL_DETAILS -> R.string.shred_details to R.string.shred_details_what
    ShredPart.HISTORY -> R.string.shred_history to R.string.shred_history_what
    ShredPart.IMAGE_CACHE -> R.string.shred_pictures to R.string.shred_pictures_what
}

/** [everything]: the "Delete everything" page; otherwise the person ticks the parts. */
@Composable
internal fun ShredPage(vm: ShredViewModel, everything: Boolean, onBack: () -> Unit, onKeepCopy: () -> Unit) {
    val ui = vm.ui.collectAsStateWithLifecycle().value
    val leave = { if (!ui.busy) { vm.leave(); onBack() } }
    BackHandler(onBack = leave)
    var ticked by rememberSaveable { mutableStateOf(if (everything) ShredPart.entries.map { it.name } else emptyList()) }
    val parts = ticked.map(ShredPart::valueOf).toSet()
    val all = parts.size == ShredPart.entries.size

    SettingsPage(stringResource(if (everything) R.string.shred_all_title else R.string.shred_choose_title), leave) {
        val result = ui.result
        when {
            ui.busy -> Working(R.string.shred_working)
            result == ShredResult.Done -> {
                Result(R.string.shred_done)
                Wide(R.string.settings_done, onClick = leave)
            }
            result == ShredResult.AppWillClose -> Result(R.string.shred_closing)
            result is ShredResult.Incomplete -> {
                Result(R.string.shred_incomplete)
                result.parts.forEach { Note(stringResource(nameOf(it).first), error = true) }
                Wide(R.string.shred_retry) { vm.delete(result.parts) }
            }
            else -> {
                if (everything) {
                    Note(stringResource(R.string.shred_all_what))
                } else {
                    RowBox(Modifier.padding(top = Spacing.s)) {
                        ShredPart.entries.forEachIndexed { index, part ->
                            if (index > 0) BoxDivider()
                            PartRow(part, part in parts) { on -> ticked = if (on) ticked + part.name else ticked - part.name }
                        }
                    }
                }
                if (all) Note(stringResource(R.string.shred_closes))
                Note(stringResource(R.string.shred_forever), Modifier.padding(top = Spacing.s))
                OutlineButton(stringResource(R.string.shred_copy_first), onKeepCopy, Modifier.fillMaxWidth())
                if (parts.isNotEmpty()) Confirm(parts) { vm.delete(parts) }
                PrimaryButton(stringResource(R.string.shred_keep), leave, Modifier.fillMaxWidth().padding(top = Spacing.m))
            }
        }
    }
}

/** At the start of the app: an erase that was cut off could not remove [left]. "Try again" or go on. */
@Composable
fun ShredUnfinishedScreen(services: AppServices, left: Set<ShredPart>, onDone: () -> Unit) {
    val vm: ShredViewModel = viewModel(
        factory = viewModelFactory { initializer { ShredViewModel(services, ShredUi(result = ShredResult.Incomplete(left))) } },
    )
    Box(Modifier.fillMaxSize().background(StashistaTheme.colors.background)) {
        ShredPage(vm, everything = false, onBack = onDone, onKeepCopy = {})
    }
}

@Composable
private fun PartRow(part: ShredPart, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = StashistaTheme.colors
    val (title, what) = nameOf(part)
    Row(
        Modifier.fillMaxWidth().heightIn(min = Sizes.settingsRow)
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(horizontal = Spacing.m, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Sizes.rowGap),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyMedium, color = colors.text)
            Text(stringResource(what), style = MaterialTheme.typography.bodySmall, color = colors.text2)
        }
        Checkbox(checked, null)
    }
}

/** The typed word, then the phone's PIN or fingerprint; a phone without a screen lock holds the button instead. */
@Composable
private fun Confirm(parts: Set<ShredPart>, onConfirmed: () -> Unit) {
    val context = LocalContext.current
    val guard = remember(context) { context.getSystemService(KeyguardManager::class.java) }
    val word = stringResource(R.string.shred_word)
    var typed by rememberSaveable { mutableStateOf("") }
    val ready = typed.trim().equals(word, ignoreCase = true)
    val pin = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) onConfirmed()
    }
    val title = stringResource(R.string.shred_pin_title)
    AppTextField(typed, { typed = it }, Modifier.padding(top = Spacing.m), label = stringResource(R.string.shred_type, word))
    // Only a phone with no screen lock skips the PIN.
    @Suppress("DEPRECATION") // the replacement needs a new library
    val ask = if (guard.isDeviceSecure) guard.createConfirmDeviceCredentialIntent(title, null) else null
    if (ask != null) {
        OutlineButton(
            stringResource(R.string.shred_delete), { pin.launch(ask) }, Modifier.fillMaxWidth().padding(top = Spacing.s),
            enabled = ready, danger = true,
        )
    } else {
        HoldButton(ready, onConfirmed)
    }
}

/** Deletes after 5 seconds of holding; letting go cancels. TalkBack: activate to start, activate again to stop. */
@Composable
private fun HoldButton(enabled: Boolean, onHeld: () -> Unit) {
    val colors = StashistaTheme.colors
    var holding by remember { mutableStateOf(false) }
    val done by rememberUpdatedState(onHeld)
    LaunchedEffect(holding, enabled) {
        if (holding && enabled) {
            delay(HOLD_MS)
            done()
        }
    }
    Box(
        Modifier.fillMaxWidth().padding(top = Spacing.s).heightIn(min = Sizes.button)
            .border(Sizes.chipLine, if (enabled) colors.error else colors.outline, StashistaTheme.shapes.button)
            .pointerInput(enabled) {
                if (enabled) {
                    detectTapGestures(onPress = {
                        holding = true
                        tryAwaitRelease()
                        holding = false
                    })
                }
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick {
                    if (enabled) holding = !holding
                    true
                }
            }
            .padding(Spacing.s),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(if (holding && enabled) R.string.shred_holding else R.string.shred_hold),
            color = if (enabled) colors.error else colors.text2,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
        )
    }
}

internal const val HOLD_MS = 5_000L
