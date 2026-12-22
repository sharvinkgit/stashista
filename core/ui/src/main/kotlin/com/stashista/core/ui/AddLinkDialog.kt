package com.stashista.core.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.stashista.core.model.UrlSafety
import com.stashista.core.ui.shell.AppTextField
import com.stashista.core.ui.shell.OutlineButton

private val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")
private const val MAX_TITLE = 200

/** Typed text to a checked address: "example.com" gets https://, and only what [UrlSafety] accepts comes out. */
internal fun typedLink(raw: String): String? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    return UrlSafety.parse(if (SCHEME.containsMatchIn(text)) text else "https://$text")?.url
}

/**
 * Add link. [clipboardHasText] only says whether to show Paste; the clipboard is read by [readClipboard] when Paste
 * is tapped (FIX-17), so Android shows no warning on open. [onAdd] gets a checked address and a title or null.
 */
@Composable
fun AddLinkDialog(
    clipboardHasText: Boolean,
    readClipboard: () -> String?,
    onAdd: (url: String, title: String?) -> Unit,
    onDismiss: () -> Unit,
) = StashistaDialog(onDismiss) { AddLinkPanel(clipboardHasText, readClipboard, onAdd, onDismiss) }

@Composable
internal fun AddLinkPanel(
    clipboardHasText: Boolean,
    readClipboard: () -> String?,
    onAdd: (url: String, title: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var link by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    DialogPanel(
        stringResource(R.string.add_link_title), stringResource(R.string.add_link_add),
        {
            val url = typedLink(link)
            when {
                url != null -> onAdd(url, title.trim().ifEmpty { null })
                link.isBlank() -> error = R.string.add_link_err_empty
                else -> error = R.string.add_link_err_invalid
            }
        },
        onDismiss,
    ) {
        AppTextField(
            link, { link = it; error = null },
            label = stringResource(R.string.add_link_field),
            error = error?.let { stringResource(it) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        if (clipboardHasText) {
            OutlineButton(
                stringResource(R.string.add_link_paste),
                {
                    val text = readClipboard()?.trim()
                    if (text.isNullOrEmpty()) error = R.string.add_link_err_clipboard else { link = text; error = null }
                },
                small = true,
            )
        }
        AppTextField(title, { title = it.take(MAX_TITLE) }, label = stringResource(R.string.add_link_title_field))
    }
}
