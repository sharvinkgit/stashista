package com.stashista.feature.you

import com.stashista.core.ui.consentNoteRes
import android.content.Context
import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaLogo
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AiReach
import com.stashista.core.model.AppServices
import com.stashista.core.model.Usernames
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.RowBox
import com.stashista.core.ui.shell.SectionLabel
import com.stashista.core.ui.shell.ToggleRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.stashista.core.ui.R as CoreR

private const val PREFS = "first_start"
private const val DONE = "done"

private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

/**
 * Whether to show [FirstStartScreen]: only on a new install that has not finished it and has no name. An app that was
 * updated belongs to someone who already uses it, so they are never sent through it.
 */
suspend fun needsFirstStart(context: Context, services: AppServices): Boolean {
    val new = withContext(Dispatchers.IO) {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        !prefs(context).getBoolean(DONE, false) && info.firstInstallTime == info.lastUpdateTime
    }
    return new && services.settings.settings.filterNotNull().first().username == null
}

/** One page: your name, how to save from other apps, and the AI question. "Later" keeps everything as it is. */
@Composable
fun FirstStartScreen(services: AppServices, onDone: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val colors = StashistaTheme.colors
    val app = stringResource(CoreR.string.app_name)
    var name by rememberSaveable { mutableStateOf("") }
    var useAi by rememberSaveable { mutableStateOf(false) }
    // Only companies this build has a key for; any other is asked about when its key is added.
    val companies = services.ai.reach.collectAsStateWithLifecycle(AiReach(listOf("Groq"))).value.companies
    val choices = services.ai.keyChoices.filter { companies.containsAll(it.companies) }

    fun finish(save: Boolean) {
        scope.launch {
            val clean = Usernames.clean(name)
            if (save) {
                // The same two settings the AI page writes; a "no" changes nothing.
                services.settings.update {
                    it.copy(
                        username = clean.ifEmpty { it.username },
                        aiOn = it.aiOn || useAi,
                        aiCompanies = if (useAi) it.aiCompanies + companies else it.aiCompanies,
                    )
                }
            }
            withContext(Dispatchers.IO) { prefs(context).edit().putBoolean(DONE, true).commit() }
            onDone()
        }
    }

    Page(null, {}) {
        Column(Modifier.fillMaxWidth().padding(top = Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally) {
            StashistaLogo(Modifier.size(64.dp))
            Text(
                stringResource(R.string.you_welcome, app),
                Modifier.padding(top = Spacing.s).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
                textAlign = TextAlign.Center,
            )
        }
        Column(Modifier.padding(top = Spacing.l)) { NameField(name) { name = it } }

        SectionLabel(stringResource(R.string.you_how_title))
        RowBox {
            Body(stringResource(R.string.you_how_body, app))
        }

        SectionLabel(stringResource(R.string.you_ai_title))
        RowBox {
            ToggleRow(stringResource(R.string.you_ai_use), useAi, { useAi = it }, icon = StashistaIcons.Spark)
            Body(stringResource(R.string.you_ai_sent, ListFormatter.getInstance().format(companies)))
            choices.forEach { choice -> (consentNoteRes(choice)?.let { stringResource(it) } ?: choice.consentNote)?.let { Body(it) } }
            Body(stringResource(CoreR.string.ai_can_be_wrong))
            Body(stringResource(R.string.you_ai_later))
        }

        PrimaryButton(
            stringResource(R.string.you_continue),
            { finish(true) },
            Modifier.fillMaxWidth().padding(top = Spacing.l),
            enabled = Usernames.clean(name).let { it.isEmpty() || Usernames.isValid(it) },
        )
        OutlineButton(stringResource(R.string.you_later), { finish(false) }, Modifier.fillMaxWidth().padding(top = Spacing.s))
    }
}

@Composable
private fun Body(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = Spacing.m, vertical = Spacing.s),
        style = MaterialTheme.typography.bodyMedium,
        color = StashistaTheme.colors.text2,
    )
}
