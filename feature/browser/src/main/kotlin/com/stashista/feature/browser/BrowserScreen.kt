package com.stashista.feature.browser

import com.stashista.core.ui.shownLabel
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.view.View
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.HistoryEntry
import com.stashista.core.ui.SecureFlag
import com.stashista.core.ui.SecureWindow
import com.stashista.core.ui.failureRes
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.BoxDivider
import com.stashista.core.ui.shell.IconTouch
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.RowBox
import com.stashista.core.ui.shell.SectionLabel
import com.stashista.core.ui.shell.ToastHost
import com.stashista.core.ui.shell.ToastMessage
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** How long Fill waits for a page script before it gives up. A busy page must not keep Fill spinning. */
private const val SCRIPT_TIMEOUT_MILLIS = 10_000L

private val BOTTOM_BAR = 56.dp

/** [FillPage] over the real WebView. The address comes from the WebView, never from the page's own script. */
private class WebViewFillPage(private val webView: WebView, private val state: BrowserPageState) : FillPage {
    override val url: String? get() = webView.url
    override val generation: Long get() = state.generation
    override suspend fun run(script: String): String? = withTimeoutOrNull(SCRIPT_TIMEOUT_MILLIS) {
        suspendCancellableCoroutine { cont -> webView.evaluateJavascript(script) { if (cont.isActive) cont.resume(it) } }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current != null) {
        if (current is Activity) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}

/** Starts a rebuilt intent from the screen's activity. False when no app takes it. */
private fun startIntent(context: Context, intent: Intent): Boolean = try {
    val activity = context.findActivity()
    if (activity != null) activity.startActivity(intent) else context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    false
} catch (e: SecurityException) {
    false
}

/** The name of the app a rebuilt intent would open, or null when Android does not say. */
private fun appLabel(context: Context, target: ExternalTarget): String? = try {
    val intent = ExternalLinks.intentFor(target) ?: return null
    val pm = context.packageManager
    pm.resolveActivity(intent, 0)?.takeIf { it.activityInfo?.packageName != context.packageName }
        ?.loadLabel(pm)?.toString()?.let { cleanTitle(it).take(60) }?.ifBlank { null }
} catch (e: RuntimeException) {
    null
}

/**
 * The in-app browser (PARITY K01 to K12). One WebView with the settings of [applyBrowserSettings]; Save uses the normal
 * pipeline; Fill is two steps with a preview; other apps open only after a tap and a question.
 */
@Composable
fun BrowserScreen(services: AppServices, nav: AppNavigator, initialUrl: String? = null, startWithHistory: Boolean = false) {
    val vm: BrowserViewModel = viewModel(
        factory = viewModelFactory { initializer { BrowserViewModel(services, createSavedStateHandle(), initialUrl, startWithHistory) } },
    )
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state = remember { BrowserPageState(vm.startUrl) }
    var crashes by remember { mutableIntStateOf(0) }
    var editingAddress by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val showHistory = vm.showHistory.collectAsStateWithLifecycle().value
    val fill = vm.fill.collectAsStateWithLifecycle().value
    val external = vm.external.collectAsStateWithLifecycle().value
    val notice = vm.notice.collectAsStateWithLifecycle().value
    val recent = vm.recent.collectAsStateWithLifecycle().value
    val history = vm.history.collectAsStateWithLifecycle().value

    // <input type="file">: the WebView's callback is answered with the picker's result.
    val pending = remember { arrayOfNulls<ValueCallback<Array<Uri>>>(1) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        pending[0]?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
        pending[0] = null
    }

    val webView = remember(crashes) {
        createBrowserWebView(context).also { view ->
            view.webViewClient = BrowserWebClient(
                state, context.packageName,
                onPageLoaded = vm::pageLoaded,
                onAskExternal = vm::askExternal,
                onLoadInstead = { url -> view.loadUrl(url) },
                onCrashed = {
                    state.hasPage = false
                    state.loading = false
                    crashes++
                    vm.show(BrowserNotice.PageCrashed)
                },
            )
            view.webChromeClient = BrowserChromeClient(state) { callback, params ->
                pending[0]?.onReceiveValue(null)
                pending[0] = callback
                try {
                    picker.launch(params.createIntent())
                    true
                } catch (e: ActivityNotFoundException) {
                    pending[0] = null
                    vm.show(BrowserNotice.NoFilePicker)
                    false
                }
            }
            view.setDownloadListener { url, _, _, _, _ -> vm.download(url) }
            if (crashes == 0) vm.startUrl?.let(view::loadUrl)
        }
    }
    // A preview or an app question belongs to the page it was made on.
    LaunchedEffect(state) {
        snapshotFlow { state.generation }.distinctUntilChanged().drop(1).collect { vm.pageChanged() }
    }
    DisposableEffect(lifecycleOwner, webView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> webView.onResume()
                Lifecycle.Event.ON_PAUSE -> webView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun load(input: String) {
        val url = vm.addressToLoad(input) ?: return
        focusManager.clearFocus()
        editingAddress = false
        state.hasPage = true
        state.url = url
        state.title = ""
        webView.loadUrl(url)
    }

    fun copy(url: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("link", url))
        vm.show(BrowserNotice.LinkCopied)
    }

    fun startFill() = vm.startFill(WebViewFillPage(webView, state), state.hasPage)

    BackHandler {
        when {
            showHistory -> vm.setShowHistory(false)
            editingAddress -> { editingAddress = false; focusManager.clearFocus() }
            state.hasPage && webView.canGoBack() -> webView.goBack()
            else -> nav.back()
        }
    }

    var toast by remember { mutableStateOf<ToastMessage?>(null) }
    LaunchedEffect(notice) {
        val n = notice ?: return@LaunchedEffect
        vm.noticeShown()
        toast = ToastMessage(noticeText(context, n))
    }

    Box(Modifier.fillMaxSize().background(StashistaTheme.colors.background).imePadding()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
            BrowserTopBar(state, editingAddress, { editingAddress = true }, { editingAddress = false; focusManager.clearFocus() }, ::load, nav::back)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                key(crashes) {
                    AndroidView(
                        factory = { webView },
                        modifier = Modifier.fillMaxSize(),
                        onRelease = ::destroyWebView,
                        update = { it.visibility = if (state.hasPage && !showHistory) View.VISIBLE else View.INVISIBLE },
                    )
                }
                if (!state.hasPage) StartPage(recent, ::load) { vm.setShowHistory(true) }
                if (state.hasPage && state.loading) {
                    LinearProgressIndicator(
                        { state.progress.coerceIn(5, 100) / 100f },
                        Modifier.fillMaxWidth().height(3.dp).align(Alignment.TopCenter),
                        color = StashistaTheme.colors.primary,
                        trackColor = StashistaTheme.colors.container,
                    )
                }
                if (state.hasPage && !editingAddress) {
                    ExtendedFloatingActionButton(
                        onClick = ::startFill,
                        icon = {
                            if (fill == FillUi.Working) CircularProgressIndicator(Modifier.size(20.dp), StashistaTheme.colors.onAction, strokeWidth = 2.dp)
                            else Icon(StashistaIcons.Person, null)
                        },
                        text = { Text(stringResource(R.string.browser_fill)) },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.l),
                        shape = StashistaTheme.shapes.button,
                        containerColor = StashistaTheme.colors.action,
                        contentColor = StashistaTheme.colors.onAction,
                    )
                }
            }
            BrowserBottomBar(
                state,
                onBack = { if (webView.canGoBack()) webView.goBack() },
                onForward = { if (webView.canGoForward()) webView.goForward() },
                onReloadOrStop = { if (state.loading) { webView.stopLoading(); state.loading = false } else webView.reload() },
                onHome = nav::back,
                onSave = { if (state.hasPage) vm.save(state.url, state.title) else vm.show(BrowserNotice.OpenPageFirst) },
                onHistory = { vm.setShowHistory(true) },
                onOpenExternal = { if (state.isWebUrl) vm.openExternal(state.url) else vm.show(BrowserNotice.OpenPageFirst) },
                onShare = { if (state.isWebUrl) vm.share(state.url, state.title) else vm.show(BrowserNotice.OpenPageFirst) },
                onCopy = { if (state.url.isNotBlank()) copy(state.url) },
                onFill = ::startFill,
                onClearHistory = { confirmClear = true },
            )
        }
        if (showHistory) {
            HistoryContent(
                history, onBack = { vm.setShowHistory(false) }, onOpen = ::load, onCopy = ::copy, onDelete = vm::deleteHistory,
                onClear = { clearWebData(context, webView); vm.clearHistory() }, onRetry = vm::retryHistory,
                modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
            )
        }
        // Drawn last: above the page, the history page and, through imePadding on the Box, the keyboard.
        ToastHost(
            toast, onDone = { toast = null },
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                .padding(bottom = if (showHistory) Spacing.s else BOTTOM_BAR + Spacing.s),
        )
    }

    (fill as? FillUi.Preview)?.let { ui ->
        FillPreviewDialog(ui.preview, vm::setTicked, onFill = { vm.confirmFill(WebViewFillPage(webView, state)) }, onCancel = vm::cancelFill)
    }
    external?.let { target ->
        val label = remember(target) { appLabel(context, target) }
        ExternalDialog(
            label,
            onOpen = { vm.confirmExternal { startIntent(context, it) }?.let(webView::loadUrl) },
            onCancel = vm::dismissExternal,
        )
    }
    if (confirmClear) {
        ClearHistoryDialog(onDismiss = { confirmClear = false }, onConfirm = {
            confirmClear = false
            clearWebData(context, webView)
            vm.clearHistory()
        })
    }
}

private fun noticeText(context: Context, n: BrowserNotice): String = when (n) {
    BrowserNotice.Saved -> context.getString(R.string.browser_saved)
    is BrowserNotice.AlreadySaved -> context.getString(R.string.browser_already, n.title.take(80))
    BrowserNotice.OpenPageFirst -> context.getString(R.string.browser_open_page_first)
    BrowserNotice.OpenFormFirst -> context.getString(R.string.browser_open_form_first)
    BrowserNotice.NoDetails -> context.getString(R.string.browser_no_details)
    BrowserNotice.NoFields -> context.getString(R.string.browser_no_fields)
    is BrowserNotice.Filled -> if (n.count == 1) context.getString(R.string.browser_filled_one) else context.getString(R.string.browser_filled, n.count)
    BrowserNotice.HttpsOnly -> context.getString(R.string.browser_https_only)
    BrowserNotice.PageChanged -> context.getString(R.string.browser_page_changed)
    BrowserNotice.TooLarge -> context.getString(R.string.browser_too_large)
    BrowserNotice.NoApp -> context.getString(R.string.browser_no_app)
    BrowserNotice.LinkCopied -> context.getString(R.string.browser_link_copied)
    BrowserNotice.HistoryCleared -> context.getString(R.string.browser_history_cleared)
    BrowserNotice.DownloadNoApp -> context.getString(R.string.browser_download_no_app)
    BrowserNotice.DownloadBad -> context.getString(R.string.browser_download_bad)
    BrowserNotice.NoFilePicker -> context.getString(R.string.browser_no_picker)
    BrowserNotice.PageCrashed -> context.getString(R.string.browser_page_crashed)
    is BrowserNotice.Problem -> context.getString(failureRes(n.reason))
}

/**
 * "Fill on **host**?" with each field and value, all tickable (SECURITY_PLAN 8 step 4). The host is the real one from
 * the WebView's address (`xn--` for look-alikes). Page labels are cleaned and shown second, under the user's own label.
 */
@Composable
internal fun FillPreviewDialog(preview: FillPreview, onTick: (Int, Boolean) -> Unit, onFill: () -> Unit, onCancel: () -> Unit) {
    val colors = StashistaTheme.colors
    SecureWindow() // the person's values: no screenshots and a blank recent-apps picture while they are up
    AppSheet(stringResource(R.string.browser_fill_title, preview.host), onCancel) {
        SecureSheetWindow()
        Text(
            stringResource(R.string.browser_fill_body), Modifier.padding(bottom = Spacing.s),
            style = MaterialTheme.typography.bodyMedium, color = colors.text2,
        )
        preview.items.forEach { item ->
            key(item.index) {
                Row(
                    Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.touchTarget)
                        .toggleable(item.ticked, role = Role.Checkbox) { onTick(item.index, it) }
                        .padding(vertical = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(item.ticked, null)
                    Column(Modifier.weight(1f).padding(start = Spacing.s)) {
                        Text(shownLabel(item.detailLabel), style = MaterialTheme.typography.labelLarge, color = colors.text, fontWeight = FontWeight.SemiBold)
                        Text(item.value, style = MaterialTheme.typography.bodyMedium, color = colors.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(
                            stringResource(R.string.browser_fill_field, item.pageLabel),
                            style = MaterialTheme.typography.bodySmall, color = colors.text2, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        // Fill is last: the sheet's lowest button sits below where the Fill button was, so a double tap cannot confirm.
        OutlineButton(stringResource(android.R.string.cancel), onCancel, Modifier.fillMaxWidth().padding(top = Spacing.s))
        PrimaryButton(
            stringResource(R.string.browser_fill_confirm), onFill, Modifier.fillMaxWidth().padding(top = Spacing.s),
            enabled = preview.items.any { it.ticked },
        )
    }
}

/** The same protection for the sheet's own window, whatever the flag of the window under it. */
@Composable
private fun SecureSheetWindow() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    DisposableEffect(window) {
        window?.let(SecureFlag::acquire)
        onDispose { window?.let(SecureFlag::release) }
    }
}

/** "Open in another app?" Nothing starts until Open is tapped. */
@Composable
internal fun ExternalDialog(appLabel: String?, onOpen: () -> Unit, onCancel: () -> Unit) {
    AppSheet(stringResource(R.string.browser_open_app_title), onCancel) {
        Text(
            stringResource(R.string.browser_open_app_body, appLabel ?: stringResource(R.string.browser_open_app_unknown)),
            Modifier.padding(vertical = Spacing.s),
            style = MaterialTheme.typography.bodyMedium, color = StashistaTheme.colors.text2,
        )
        OutlineButton(stringResource(android.R.string.cancel), onCancel, Modifier.fillMaxWidth())
        PrimaryButton(stringResource(R.string.browser_open_app_confirm), onOpen, Modifier.fillMaxWidth().padding(top = Spacing.s))
    }
}

@Composable
private fun BrowserTopBar(
    state: BrowserPageState,
    editing: Boolean,
    onStartEditing: () -> Unit,
    onCancelEditing: () -> Unit,
    onSubmit: (String) -> Unit,
    onClose: () -> Unit,
) {
    val colors = StashistaTheme.colors
    Row(
        Modifier.fillMaxWidth().background(colors.surface).defaultMinSize(minHeight = 64.dp).padding(horizontal = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTouch(StashistaIcons.Close, stringResource(R.string.browser_close), onClose)
        if (editing) {
            AddressField(if (state.hasPage) state.url else "", onSubmit, Modifier.weight(1f), autoFocus = true)
            OutlineButton(stringResource(R.string.browser_cancel), onCancelEditing, Modifier.padding(horizontal = Spacing.xs), small = true)
        } else {
            val host = AddressInput.displayHost(state.url)
            val editLabel = stringResource(R.string.browser_edit_address)
            Column(
                Modifier.weight(1f).padding(vertical = Spacing.xs).clip(StashistaTheme.shapes.field)
                    .background(colors.background).border(Sizes.fieldLine, colors.line, StashistaTheme.shapes.field)
                    .clickable(onClickLabel = editLabel, onClick = onStartEditing)
                    .defaultMinSize(minHeight = Spacing.touchTarget)
                    .padding(horizontal = Spacing.m, vertical = Spacing.xs),
            ) {
                Text(
                    when {
                        !state.hasPage -> stringResource(R.string.browser_new_tab)
                        state.title.isNotBlank() -> state.title
                        host.isNotBlank() -> host
                        else -> state.url
                    },
                    style = MaterialTheme.typography.titleMedium, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!state.hasPage) {
                        Text(stringResource(R.string.browser_address_hint), style = MaterialTheme.typography.bodySmall, color = colors.text2)
                    } else {
                        if (state.isHttps) {
                            Icon(StashistaIcons.Lock, stringResource(R.string.browser_secure), Modifier.size(12.dp), tint = colors.text2)
                            Spacer(Modifier.width(Spacing.xs))
                        } else if (state.isHttp) {
                            Icon(StashistaIcons.Warning, null, Modifier.size(12.dp), tint = colors.error)
                            Spacer(Modifier.width(Spacing.xs))
                            Text(stringResource(R.string.browser_not_secure) + " · ", style = MaterialTheme.typography.bodySmall, color = colors.error)
                        }
                        Text(host.ifBlank { state.url }, style = MaterialTheme.typography.bodySmall, color = colors.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun AddressField(initialText: String, onSubmit: (String) -> Unit, modifier: Modifier = Modifier, autoFocus: Boolean = false) {
    var value by remember { mutableStateOf(TextFieldValue(initialText, selection = TextRange(0, initialText.length))) }
    val focus = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    OutlinedTextField(
        value = value,
        onValueChange = { value = it },
        singleLine = true,
        placeholder = { Text(stringResource(R.string.browser_address_hint)) },
        leadingIcon = { Icon(StashistaIcons.Search, null) },
        trailingIcon = {
            if (value.text.isNotEmpty()) {
                IconButton({ value = TextFieldValue("") }) { Icon(StashistaIcons.Close, stringResource(R.string.browser_clear_text)) }
            }
        },
        shape = StashistaTheme.shapes.field,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = StashistaTheme.colors.surface, unfocusedContainerColor = StashistaTheme.colors.surface,
            focusedBorderColor = StashistaTheme.colors.primary, unfocusedBorderColor = StashistaTheme.colors.outline,
        ),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false,
            keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go,
        ),
        keyboardActions = KeyboardActions(onGo = { onSubmit(value.text) }),
        modifier = modifier.focusRequester(focus),
    )
}

/** Shown instead of a blank page: intro, address field, 12 recent pages and "See all" (PARITY K04). */
@Composable
internal fun StartPage(recent: List<HistoryEntry>, onSubmit: (String) -> Unit, onOpenHistory: () -> Unit) {
    val colors = StashistaTheme.colors
    LazyColumn(
        Modifier.fillMaxSize().background(colors.background),
        contentPadding = PaddingValues(horizontal = Spacing.screenEdge, vertical = Spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        item(key = "intro") {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                Text(
                    stringResource(R.string.browser_start_title), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall, color = colors.text,
                )
                Text(stringResource(R.string.browser_start_body), style = MaterialTheme.typography.bodyMedium, color = colors.text2)
                AddressField("", onSubmit, Modifier.fillMaxWidth())
                Spacer(Modifier.height(Spacing.s))
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel(stringResource(R.string.browser_recent), Modifier.weight(1f))
                    OutlineButton(stringResource(R.string.browser_see_all), onOpenHistory, small = true)
                }
                RowBox {
                    recent.forEachIndexed { i, entry ->
                        if (i > 0) BoxDivider()
                        val host = remember(entry.url) { AddressInput.displayHost(entry.url) }
                        Column(
                            Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.touchTarget).clickable { onSubmit(entry.url) }
                                .padding(horizontal = Spacing.m, vertical = Spacing.s),
                        ) {
                            Text(
                                cleanTitle(entry.title).ifBlank { host.ifBlank { entry.url } },
                                style = MaterialTheme.typography.bodyLarge, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(host.ifBlank { entry.url }, style = MaterialTheme.typography.bodySmall, color = colors.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowserBottomBar(
    state: BrowserPageState,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onHome: () -> Unit,
    onSave: () -> Unit,
    onHistory: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onFill: () -> Unit,
    onClearHistory: () -> Unit,
) {
    val colors = StashistaTheme.colors
    var menuOpen by remember { mutableStateOf(false) }
    val pageActions = state.hasPage && state.isWebUrl
    Column(Modifier.background(colors.surface)) {
        HorizontalDivider(color = colors.line)
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().height(BOTTOM_BAR),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val icons = IconButtonDefaults.iconButtonColors(contentColor = colors.text)
            IconButton(onBack, enabled = state.hasPage && state.canGoBack, colors = icons) { Icon(StashistaIcons.Back, stringResource(R.string.browser_back)) }
            IconButton(onForward, enabled = state.hasPage && state.canGoForward, colors = icons) { Icon(StashistaIcons.Forward, stringResource(R.string.browser_forward)) }
            IconButton(onReloadOrStop, enabled = state.hasPage, colors = icons) {
                if (state.loading) Icon(StashistaIcons.Close, stringResource(R.string.browser_stop))
                else Icon(StashistaIcons.Refresh, stringResource(R.string.browser_reload))
            }
            IconButton(onHome, colors = icons) { Icon(StashistaIcons.Home, stringResource(R.string.browser_home)) }
            FilledIconButton(
                onSave, enabled = pageActions,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.action, contentColor = colors.onAction),
            ) { Icon(StashistaIcons.Add, stringResource(R.string.browser_save)) }
            IconButton(onHistory, colors = icons) { Icon(StashistaIcons.History, stringResource(R.string.browser_history)) }
            Box {
                IconButton({ menuOpen = true }, colors = icons) { Icon(StashistaIcons.More, stringResource(R.string.browser_more)) }
                DropdownMenu(menuOpen, { menuOpen = false }, shape = StashistaTheme.shapes.menu, containerColor = colors.surface) {
                    ScaledText {
                        DropdownMenuItem({ Text(stringResource(R.string.browser_save)) }, { menuOpen = false; onSave() }, enabled = pageActions)
                        DropdownMenuItem({ Text(stringResource(R.string.browser_menu_fill)) }, { menuOpen = false; onFill() }, enabled = state.hasPage)
                        DropdownMenuItem({ Text(stringResource(R.string.browser_menu_external)) }, { menuOpen = false; onOpenExternal() }, enabled = pageActions)
                        DropdownMenuItem({ Text(stringResource(R.string.browser_menu_share)) }, { menuOpen = false; onShare() }, enabled = pageActions)
                        DropdownMenuItem({ Text(stringResource(R.string.browser_menu_copy)) }, { menuOpen = false; onCopy() }, enabled = state.hasPage && state.url.isNotBlank())
                        HorizontalDivider()
                        DropdownMenuItem({ Text(stringResource(R.string.browser_history)) }, { menuOpen = false; onHistory() })
                        DropdownMenuItem({ Text(stringResource(R.string.history_clear), color = colors.error) }, { menuOpen = false; onClearHistory() })
                    }
                }
            }
        }
    }
}
