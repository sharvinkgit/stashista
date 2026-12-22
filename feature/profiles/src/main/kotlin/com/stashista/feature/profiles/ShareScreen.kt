package com.stashista.feature.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.FolderSourceRef
import com.stashista.core.model.FolderSourceRefs
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.Outcome
import com.stashista.core.model.PrivacyWarning
import com.stashista.core.model.SharePlan
import com.stashista.core.model.ShareTarget
import com.stashista.core.model.Usernames
import com.stashista.core.model.allFolderPaths
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.failureText
import com.stashista.core.ui.share.ShareLinkSheet
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.AppTextField
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.SectionLabel
import com.stashista.core.ui.shell.ToggleRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the file says about the collection besides its links and folders. */
internal data class Sent(val name: String? = null, val about: String? = null, val owner: String? = null, val hasPhoto: Boolean = false)

internal data class ShareState(
    val plan: Load<SharePlan> = Load.Loading,
    val sent: Sent = Sent(),
    val ticked: Set<String> = emptySet(), // folder paths; "" = links without a folder
    val included: Set<Long> = emptySet(),
    val withPhoto: Boolean = false,
    val working: Boolean = false,
    val failure: Failure? = null,
    val askName: ShareTarget? = null,
)

internal class ShareViewModel(private val services: AppServices, private val ref: FolderSourceRef) : ViewModel() {
    private val mutable = MutableStateFlow(ShareState())
    val state = mutable.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            mutable.value = ShareState()
            mutable.value = try {
                val plan = services.sharing.plan(ref)
                val loose = plan.links.any { it.allFolderPaths.isEmpty() }
                ShareState(
                    plan = Load.Ready(plan),
                    sent = sent(),
                    ticked = plan.tree.nodes.mapTo(HashSet()) { it.path }.apply { if (loose) add("") },
                    included = plan.links.map { it.id }.filterNot { it in plan.warnings }.toSet(),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ShareState(plan = Load.Failed(Failure.STORAGE))
            }
        }
    }

    private suspend fun sent(): Sent = when (ref) {
        is FolderSourceRef.MyProfile -> services.profiles.mine(ref.id).let { Sent(it?.name, it?.about, null, it?.photoFile != null) }
        is FolderSourceRef.SavedProfile -> services.profiles.saved(ref.id).let { Sent(it?.name, it?.about, it?.ownerName, it?.photoFile != null) }
        else -> Sent()
    }

    /** A folder takes what is below it along, both ways: an unticked parent must not leave its children ticked. */
    fun tick(path: String, on: Boolean) = mutable.update { state ->
        val plan = (state.plan as? Load.Ready)?.value ?: return@update state
        val paths = if (path.isEmpty()) listOf(path) else plan.tree.nodes.map { it.path }
            .filter { it.equals(path, true) || it.startsWith("$path/", true) }
        state.copy(ticked = if (on) state.ticked + paths else state.ticked - paths.toSet(), failure = null)
    }

    fun include(id: Long, on: Boolean) = mutable.update { it.copy(included = if (on) it.included + id else it.included - id) }
    fun photo(on: Boolean) = mutable.update { it.copy(withPhoto = on) }
    fun closeName() = mutable.update { it.copy(askName = null) }

    fun send(target: ShareTarget, name: String? = null) {
        val state = mutable.value
        val plan = (state.plan as? Load.Ready)?.value ?: return
        if (state.working) return
        mutable.update { it.copy(working = true, failure = null, askName = null) }
        viewModelScope.launch {
            var failure: Failure? = null
            var ask: ShareTarget? = null
            try {
                if (name != null) services.settings.update { it.copy(username = name) }
                when (val file = services.sharing.createFile(plan, state.ticked, state.included, state.withPhoto)) {
                    is Outcome.Ok -> if (services.sender.sendFile(file.value, target) is Outcome.Failed) failure = Failure.UNSUPPORTED
                    is Outcome.Failed -> if (file.reason == Failure.EMPTY_NAME) ask = target else failure = file.reason
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = Failure.STORAGE
            }
            mutable.update { it.copy(working = false, failure = failure, askName = ask) }
        }
    }
}

@Composable
internal fun ShareScreen(services: AppServices, nav: AppNavigator, key: String) {
    val ref = remember(key) { FolderSourceRefs.decode(key) ?: FolderSourceRef.Library }
    val vm: ShareViewModel = viewModel(factory = viewModelFactory { initializer { ShareViewModel(services, ref) } })
    val state = vm.state.collectAsStateWithLifecycle().value
    val settings = services.settings.settings.collectAsStateWithLifecycle().value
    var one by remember { mutableStateOf<LinkItem?>(null) }
    val plan = (state.plan as? Load.Ready)?.value
    val chosen = remember(plan, state.ticked, state.included) { plan?.chosen(state.ticked, state.included).orEmpty() }

    Page(stringResource(R.string.share_title), nav::back) {
        if (plan == null) {
            item { LoadContent(state.plan, vm::load, stringResource(R.string.coll_failed), { false }, {}) {} }
            return@Page
        }
        item {
            val folders = state.ticked.count { it.isNotEmpty() }
            Text(
                stringResource(
                    R.string.share_sends,
                    pluralStringResource(R.plurals.coll_links, chosen.size, chosen.size),
                    pluralStringResource(R.plurals.coll_folders, folders, folders),
                ),
                Modifier.block(), style = MaterialTheme.typography.titleSmall, color = StashistaTheme.colors.text,
            )
        }
        if (plan.leftOut > 0) item { Note(pluralStringResource(R.plurals.share_left_out, plan.leftOut, plan.leftOut)) }
        item { Note(stringResource(R.string.share_not_locked)) }
        item {
            SectionLabel(stringResource(R.string.share_also), Modifier.padding(horizontal = Spacing.screenEdge))
            val sent = state.sent
            sent.owner?.let { Note(stringResource(R.string.share_maker, it)) }
                ?: settings?.username?.let { Note(stringResource(R.string.share_your_name, it)) }
            sent.name?.let { Note(stringResource(R.string.share_collection_name, it)) }
            sent.about?.takeIf { it.isNotBlank() }?.let { Note(stringResource(R.string.share_about, it)) }
        }
        if (state.sent.hasPhoto) item { ToggleRow(stringResource(R.string.share_photo), state.withPhoto, vm::photo) }

        val warned = plan.links.filter { it.id in plan.warnings }
        if (warned.isNotEmpty()) {
            item {
                SectionLabel(stringResource(R.string.share_private), Modifier.padding(horizontal = Spacing.screenEdge))
                Note(stringResource(R.string.share_private_note))
            }
            items(warned, key = { it.id }) { link ->
                val warning = stringResource(
                    if (plan.warnings[link.id] == PrivacyWarning.LOCAL_ADDRESS) R.string.share_warn_local else R.string.share_warn_secret,
                )
                CheckRow(link.title, link.id in state.included, { vm.include(link.id, it) }, second = "${link.domain} · $warning")
            }
        }

        val loose = plan.links.any { it.allFolderPaths.isEmpty() }
        if (plan.tree.nodes.isNotEmpty() || loose) {
            item { SectionLabel(stringResource(R.string.share_folders), Modifier.padding(horizontal = Spacing.screenEdge)) }
        }
        items(plan.tree.nodes.sortedBy { it.path.lowercase().replace('/', '\u0000') }, key = { it.path }) { node ->
            CheckRow(
                node.path.substringAfterLast('/'), node.path in state.ticked, { vm.tick(node.path, it) },
                indent = 24.dp * node.path.count { it == '/' },
            )
        }
        if (loose) item { CheckRow(stringResource(R.string.share_no_folder), "" in state.ticked, { vm.tick("", it) }) }

        state.failure?.let {
            item {
                Note(
                    when (it) {
                        Failure.NOT_FOUND -> stringResource(R.string.share_nothing)
                        Failure.TOO_LARGE -> stringResource(R.string.share_too_big)
                        Failure.UNSUPPORTED -> stringResource(R.string.share_no_app)
                        else -> failureText(it)
                    },
                    error = true,
                )
            }
        }
        if (state.working) item { Note(stringResource(R.string.share_making), announce = true) }
        item {
            val ready = chosen.isNotEmpty() && !state.working
            Column(Modifier.block().padding(top = Spacing.m), Arrangement.spacedBy(Spacing.s)) {
                if (services.sender.hasWhatsApp) {
                    PrimaryButton(stringResource(R.string.share_whatsapp), { vm.send(ShareTarget.WHATSAPP) }, Modifier.fillMaxWidth(), ready)
                }
                OutlineButton(stringResource(R.string.share_more), { vm.send(ShareTarget.ANY_APP) }, Modifier.fillMaxWidth(), ready)
                if (chosen.size == 1) {
                    OutlineButton(stringResource(R.string.share_one_link), { one = chosen.single() }, Modifier.fillMaxWidth(), ready)
                }
            }
        }
    }

    one?.let { ShareLinkSheet(it, { one = null }) }
    state.askName?.let { target ->
        var name by rememberSaveable { mutableStateOf("") }
        val clean = Usernames.clean(name)
        AppSheet(stringResource(R.string.share_name_title), vm::closeName) {
            Note(stringResource(R.string.share_name_body), Modifier.padding(bottom = Spacing.s), padded = false)
            AppTextField(
                name, { name = it }, label = stringResource(R.string.share_name_title),
                error = stringResource(R.string.share_name_rule).takeIf { clean.isNotEmpty() && !Usernames.isValid(clean) },
            )
            PrimaryButton(
                stringResource(R.string.share_name_save), { vm.send(target, clean) },
                Modifier.fillMaxWidth().padding(top = Spacing.m), enabled = Usernames.isValid(clean),
            )
        }
    }
}
