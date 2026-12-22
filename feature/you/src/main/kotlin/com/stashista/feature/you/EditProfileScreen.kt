// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.feature.you

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppServices
import com.stashista.core.model.AppSettings
import com.stashista.core.model.Failure
import com.stashista.core.model.Outcome
import com.stashista.core.model.Usernames
import com.stashista.core.ui.avatar.AvatarBuilder
import com.stashista.core.ui.avatar.AvatarRecipe
import com.stashista.core.ui.avatar.avatarRecipeOf
import com.stashista.core.ui.avatar.toJson
import com.stashista.core.ui.failureText
import com.stashista.core.ui.shell.AppTextField
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The name field, with the rule shown below it while what is typed breaks it. */
@Composable
internal fun NameField(name: String, onChange: (String) -> Unit) {
    val clean = Usernames.clean(name)
    AppTextField(
        name,
        onChange,
        label = stringResource(R.string.you_name),
        error = stringResource(R.string.you_name_rule).takeIf { clean.isNotEmpty() && !Usernames.isValid(clean) },
    )
}

/** A picture is saved as soon as it is chosen; the name with Save. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditProfileScreen(services: AppServices, onDone: () -> Unit) {
    val settings = services.settings.settings.collectAsStateWithLifecycle().value ?: return
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(settings.username.orEmpty()) }
    var link by rememberSaveable { mutableStateOf("") }
    var drawing by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Failure?>(null) }

    fun work(block: suspend () -> Unit) {
        busy = true
        problem = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = Failure.STORAGE
            } finally {
                busy = false
            }
        }
    }
    suspend fun usePhoto(source: String) {
        when (val cleaned = services.photos.clean(source)) {
            is Outcome.Ok -> services.settings.update { it.copy(photoFile = cleaned.value, avatar = null) }
            is Outcome.Failed -> problem = cleaned.reason
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) work { usePhoto(uri.toString()) }
    }

    if (drawing) {
        BackHandler { drawing = false }
        Box(
            Modifier.fillMaxSize().background(StashistaTheme.colors.background).windowInsetsPadding(WindowInsets.statusBars),
        ) {
            AvatarBuilder(
                avatarRecipeOf(settings.avatar) ?: AvatarRecipe(),
                onDone = { recipe ->
                    drawing = false
                    work { services.settings.update { it.copy(avatar = recipe.toJson(), photoFile = null) } }
                },
                onCancel = { drawing = false },
            )
        }
        return
    }

    val clean = Usernames.clean(name)
    Page(stringResource(R.string.you_edit), onDone) {
        Column(Modifier.fillMaxWidth().padding(top = Spacing.m), horizontalAlignment = Alignment.CenterHorizontally) {
            Picture(settings, 96.dp)
            FlowRow(
                Modifier.padding(top = Spacing.m),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                OutlineButton(
                    stringResource(R.string.you_picture_choose),
                    { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    enabled = !busy,
                    small = true,
                )
                OutlineButton(stringResource(R.string.you_picture_draw), { drawing = true }, enabled = !busy, small = true)
                if (settings.photoFile != null || settings.avatar != null) {
                    OutlineButton(
                        stringResource(R.string.you_picture_remove),
                        { work { services.settings.update { it.copy(photoFile = null, avatar = null) } } },
                        enabled = !busy,
                        small = true,
                    )
                }
            }
        }
        Column(Modifier.padding(top = Spacing.l)) {
            AppTextField(
                link,
                { link = it },
                label = stringResource(R.string.you_picture_link),
                trailing = {
                    OutlineButton(
                        stringResource(R.string.you_picture_get),
                        {
                            work {
                                when (val got = services.creatorService.fetchProfilePhoto(link.trim())) {
                                    is Outcome.Ok -> try {
                                        usePhoto(got.value)
                                        link = ""
                                    } finally {
                                        withContext(Dispatchers.IO) { File(got.value).delete() }
                                    }
                                    is Outcome.Failed -> problem = got.reason
                                }
                            }
                        },
                        enabled = !busy && link.isNotBlank(),
                        small = true,
                    )
                },
            )
        }
        val status = if (busy) stringResource(R.string.you_working) else problem?.let { failureText(it) }
        if (status != null) {
            Text(
                status,
                Modifier.padding(top = Spacing.s).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = if (busy) StashistaTheme.colors.text2 else StashistaTheme.colors.error,
            )
        }
        Column(Modifier.padding(top = Spacing.l)) { NameField(name) { name = it } }
        PrimaryButton(
            stringResource(R.string.you_save),
            {
                work {
                    services.settings.update { it.copy(username = clean.ifEmpty { null }) }
                    onDone()
                }
            },
            Modifier.fillMaxWidth().padding(top = Spacing.l),
            // An empty name is fine only while there was none: a shared name must not disappear by accident.
            enabled = !busy && (Usernames.isValid(clean) || (clean.isEmpty() && settings.username == null)),
        )
    }
}

