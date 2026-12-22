package com.stashista.app

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppServices
import com.stashista.core.model.AppSettings
import com.stashista.core.model.Failure
import com.stashista.core.model.ItemDraft
import com.stashista.core.model.LinkKind
import com.stashista.core.model.SafeLog
import com.stashista.core.model.SaveExtras
import com.stashista.core.model.SaveResult
import com.stashista.core.model.SaveSource
import com.stashista.core.model.ShareConfig
import com.stashista.core.model.SiteNames
import com.stashista.core.model.UrlUtils
import com.stashista.core.ui.AppLanguage
import com.stashista.core.model.shelf.Detected
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.SmartInput
import com.stashista.feature.add.suggestTags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.stashista.feature.add.R as AddR

/**
 * The small card over the other app after Share (REDESIGN 4.7, SECURITY_PLAN 7). What arrives is untrusted: only the text
 * and the subject are read, by [IncomingIntentParser]. It gives no result back and never starts anything it received.
 * It leaves [AppContainer.start] to [MainActivity], so a share does not wake the rest of the app.
 */
class ShareCardActivity : ComponentActivity() {
    private val app get() = application as StashistaApplication
    private val model by viewModels<ShareCardModel> {
        viewModelFactory { initializer { ShareCardModel(app.container.services, app.container.scope, app.container.incoming) } }
    }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppLanguage.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Light icons in both modes: the bars lie on the dark see-through layer.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        if (app.newerData) {
            setContent { StashistaTheme { ShareCardScreen(Share(ShareStep.UPDATE), locked = true, onToggle = {}, onClose = ::finish) } }
            return
        }
        hideInRecents(app.container.services.settings.settings)
        if (savedInstanceState == null) {
            model.open(intent)
        } else if (model.share == null) { // brought back after the process ended: the link was saved the first time
            finish()
            return
        }
        setContent {
            val settings by app.container.services.settings.settings.collectAsStateWithLifecycle()
            val share = model.share ?: return@setContent
            // Nothing is drawn before the settings are read, so the wrong theme never flashes.
            if (settings == null && share.step == ShareStep.SAVING) return@setContent
            if (share.step == ShareStep.OPEN) {
                LaunchedEffect(share) { openPreview(share.url) }
                return@setContent
            }
            val look = settings ?: AppSettings()
            StashistaTheme(look.isDark(), look.textScale, look.itemsPerRow, look.reduceMotion) {
                ShareCardScreen(
                    share, cardIsLocked(settings), model::toggle,
                    // Not while it is saving: the right to read a shared file ends with this screen.
                    onClose = { if (model.share?.step != ShareStep.SAVING) finish() },
                    app.container.incoming.extras, onAnswer = { keep -> app.container.incoming.answer(keep); finish() },
                )
            }
        }
    }

    /** One of our own links was shared: its preview is in the app. A new intent of ours, with the checked payload only. */
    private fun openPreview(payload: String) {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ShareConfig.LINK_PREFIX + payload), this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!app.newerData) model.open(intent)
    }

    /** Every way out comes here: Done, a tap outside, Back, and leaving for another app. */
    override fun finish() {
        if (!app.newerData) model.keepTags()
        super.finish()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }
}

/**
 * The one place that decides if the card may show names, tags and "You already have this". With app lock on it never does, also
 * while the app itself is open: the card has no check of its own. Unknown settings count as locked.
 */
internal fun cardIsLocked(settings: AppSettings?): Boolean = settings?.appLock != false

internal enum class ShareStep { SAVING, SAVED, HAVE, NO_LINK, FAILED, UPDATE, OPEN }

/** One share. A new share is a new object, so a slow earlier one can never change what the card shows now. */
internal class Share(step: ShareStep = ShareStep.SAVING) {
    var step by mutableStateOf(step)
    var name by mutableStateOf("")
    var links by mutableStateOf(1)
    var shelf by mutableStateOf(Shelf.OTHERS)
    var tags by mutableStateOf(emptyList<String>())
    var chosen by mutableStateOf(emptySet<String>())

    /** The words for FAILED. */
    var problem by mutableIntStateOf(R.string.incoming_failed)

    /** What was saved, for [ShareCardModel.keepTags]; for OPEN the payload. */
    @Volatile var url = ""
    @Volatile var since = 0L
    var tagsKept = false
}

/** [scope] is the app's: closing or rotating the card never stops a save. */
internal class ShareCardModel(
    private val services: AppServices,
    private val scope: CoroutineScope,
    private val box: IncomingBox,
) : ViewModel() {
    var share by mutableStateOf<Share?>(null)
        private set

    /** Saves the link in [intent] at once, before anything is drawn. Also a second share while the card is open. */
    fun open(intent: Intent?) {
        keepTags()
        val now = Share()
        share = now
        scope.launch {
            try {
                now.step = save(now, intent)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SafeLog.w("share", "save failed") // the reason could hold the shared text
                now.step = ShareStep.FAILED
            }
            if (now.step == ShareStep.SAVED) offerTags(now)
        }
    }

    private suspend fun save(share: Share, intent: Intent?): ShareStep = when (val incoming = IncomingIntentParser.parse(intent)) {
        is Incoming.SaveUrl -> if (incoming.source == SaveSource.SHARE) saveLink(share, incoming) else ShareStep.NO_LINK
        is Incoming.KeepFile -> keepFile(share, incoming.source)
        is Incoming.PreviewLink -> {
            share.url = incoming.payload
            ShareStep.OPEN
        }
        is Incoming.PreviewFile, Incoming.NoLink, Incoming.Ignore -> ShareStep.NO_LINK
    }

    /** A picture or PDF: the app keeps its own copy. The name and type come from the other app, so they are looked at once it is here. */
    private suspend fun keepFile(share: Share, source: String): ShareStep {
        share.problem = AddR.string.add_save_failed
        if (!box.files.admit()) {
            share.problem = R.string.card_many_files
            return ShareStep.FAILED
        }
        // The database answers only after an erase that was cut off is finished; a copy made earlier would be erased with the old files.
        withTimeoutOrNull(MAX_WAIT_MS) { services.settings.settings.filterNotNull().first() } ?: return ShareStep.FAILED
        share.since = System.currentTimeMillis()
        val result = services.pipeline.saveItem(ItemDraft(LinkKind.FILE, title = "", detail = "", tags = emptyList(), fileSource = source))
        val id = when (result) {
            is SaveResult.Saved -> result.linkId
            is SaveResult.AlreadySaved -> result.linkId
            else -> {
                when ((result as? SaveResult.Failed)?.reason) {
                    Failure.TOO_LARGE -> share.problem = AddR.string.add_too_large
                    Failure.STORAGE_FULL -> share.problem = AddR.string.add_no_room
                    else -> Unit
                }
                return ShareStep.FAILED
            }
        }
        val row = services.links.get(id) ?: return ShareStep.FAILED
        if (result is SaveResult.Saved && !isPictureOrPdf(row.title)) {
            services.pipeline.cancel(row.url, share.since)
            share.problem = R.string.card_wrong_file
            return ShareStep.FAILED
        }
        share.url = row.url
        share.name = row.title
        return if (result is SaveResult.Saved) ShareStep.SAVED else ShareStep.HAVE
    }

    /** By the ending, which decides how the file opens later. One that Android does not know opens nothing. */
    private fun isPictureOrPdf(name: String): Boolean {
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: return true
        return type.startsWith("image/") || type == "application/pdf"
    }

    private suspend fun saveLink(share: Share, incoming: Incoming.SaveUrl): ShareStep {
        share.url = incoming.url
        share.since = System.currentTimeMillis()
        val result = box.submit(incoming, share.since)
        val link = SmartInput.detect(incoming.url).firstOrNull() as? Detected.Link
        share.shelf = link?.shelf ?: Shelf.OTHERS
        share.links = incoming.links
        share.name = (result as? SaveResult.AlreadySaved)?.title ?: incoming.title ?: link?.name?.ifEmpty { null }
            ?: SiteNames.nameOf(UrlUtils.domainOf(incoming.url))
        return when (result) {
            SaveResult.Queued, is SaveResult.Saved -> ShareStep.SAVED
            is SaveResult.AlreadySaved, SaveResult.AlreadyWaiting -> ShareStep.HAVE
            SaveResult.NotALink -> ShareStep.NO_LINK
            is SaveResult.Failed -> ShareStep.FAILED
        }
    }

    /** Up to 2 from the name and 2 most used. The library is not even read while the card is locked. */
    private suspend fun offerTags(share: Share) {
        try {
            if (cardIsLocked(services.settings.settings.filterNotNull().first())) return
            val found = suggestTags(share.shelf, share.name, services.links.observeAll().first(), common = 2)
            share.tags = found.suggested.take(2) + found.common
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLog.w("share", "tags failed") // the link is saved; the card just has no tags
        }
    }

    fun toggle(tag: String) {
        val now = share ?: return
        now.chosen = if (tag in now.chosen) now.chosen - tag else now.chosen + tag
    }

    /** Writes the ticked tags once, when the card goes away: until then a tick can be taken back. */
    fun keepTags() {
        val old = share ?: return
        if (old.tagsKept || old.chosen.isEmpty()) return
        old.tagsKept = true
        val tags = old.chosen.toList()
        scope.launch {
            try {
                services.pipeline.addExtras(old.url, old.since, SaveExtras(tags))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SafeLog.w("share", "tags not written")
            }
        }
    }

    private companion object {
        const val MAX_WAIT_MS = 15_000L
    }
}
