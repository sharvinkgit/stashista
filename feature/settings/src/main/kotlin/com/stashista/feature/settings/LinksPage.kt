package com.stashista.feature.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stashista.core.designsystem.Spacing
import com.stashista.core.model.Outcome
import com.stashista.core.model.PlainError
import com.stashista.core.model.PlainExport
import com.stashista.core.model.PlainFormat
import com.stashista.core.model.PlainImport
import com.stashista.core.model.PlainLinks
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.SectionLabel
import kotlinx.coroutines.launch

private const val NAMES_SHOWN = 10

/** Links out to, and in from, a plain file (bookmarks or table). */
@Composable
internal fun LinksPage(plain: PlainLinks, onBack: () -> Unit) {
    val state = plain.state.collectAsStateWithLifecycle().value
    val leave = { plain.clear(); onBack() } // an import that is running goes on
    BackHandler(onBack = leave)
    val plan = produceState<PlainExport?>(null, state is PlainImport.Done) { value = plain.exportPlan() }.value
    var saved by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()
    fun save(target: String?, format: PlainFormat) {
        if (target != null) scope.launch { saved = plain.export(target, format) is Outcome.Ok }
    }
    val html = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) {
        save(it?.toString(), PlainFormat.HTML)
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        save(it?.toString(), PlainFormat.CSV)
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) plain.read(it.toString()) }

    SettingsPage(stringResource(R.string.links_title), leave) {
        SectionLabel(stringResource(R.string.links_import))
        when (state) {
            PlainImport.Idle -> {
                Note(stringResource(R.string.links_import_hint))
                Choose { pick.launch(arrayOf("*/*")) }
            }
            PlainImport.Reading -> Working(R.string.links_reading)
            is PlainImport.Preview -> {
                Result(R.string.links_nothing_yet)
                Note(stringResource(R.string.links_new, state.new))
                Note(stringResource(R.string.links_already, state.alreadySaved))
                Note(stringResource(R.string.links_refused, state.refused))
                if (state.new > 0) Wide(R.string.links_add, onClick = plain::add)
                OutlineButton(stringResource(R.string.personal_cancel), plain::clear, Modifier.fillMaxWidth().padding(top = Spacing.s))
            }
            is PlainImport.Adding -> {
                Note(stringResource(R.string.links_adding, state.done, state.total))
                Working(R.string.links_adding_hint)
            }
            is PlainImport.Done -> {
                Note(stringResource(R.string.links_done, state.added))
                if (state.alreadySaved > 0) Note(stringResource(R.string.links_already, state.alreadySaved))
                if (state.failed > 0) Note(stringResource(R.string.links_failed, state.failed), error = true)
                Wide(R.string.settings_done, onClick = plain::clear)
            }
            is PlainImport.Failed -> {
                Note(stringResource(errorText(state.error)), error = true)
                Choose { pick.launch(arrayOf("*/*")) }
            }
        }

        SectionLabel(stringResource(R.string.links_export))
        Note(stringResource(R.string.links_export_warning))
        if (plan != null) {
            Note(pluralStringResource(R.plurals.links_export_count, plan.links, plan.links))
            if (plan.leftOut > 0) Note(pluralStringResource(R.plurals.links_left_out, plan.leftOut, plan.leftOut))
            val private = plan.privateNames
            if (private.isNotEmpty()) {
                Note(pluralStringResource(R.plurals.links_private, private.size, private.size), error = true)
                private.take(NAMES_SHOWN).forEach { Note("• $it") }
                if (private.size > NAMES_SHOWN) Note(stringResource(R.string.links_more, private.size - NAMES_SHOWN))
            }
            saved?.let { if (it) Result(R.string.links_saved) else Note(stringResource(R.string.links_save_failed), error = true) }
            val name = stringResource(R.string.links_file_name)
            Wide(R.string.links_save_html, enabled = plan.links > 0) { saved = null; html.launch("$name.html") }
            Wide(R.string.links_save_csv, enabled = plan.links > 0) { saved = null; csv.launch("$name.csv") }
        }
    }
}

@Composable
private fun Choose(onClick: () -> Unit) = Wide(R.string.links_choose, onClick = onClick)

private fun errorText(error: PlainError) = when (error) {
    PlainError.TOO_LARGE -> R.string.links_error_large
    PlainError.DAMAGED -> R.string.links_error_damaged
    PlainError.NOTHING_FOUND -> R.string.links_error_nothing
    PlainError.STORAGE -> R.string.links_error_read
}
