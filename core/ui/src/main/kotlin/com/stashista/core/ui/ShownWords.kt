package com.stashista.core.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.stashista.core.model.AiKeyChoice
import com.stashista.core.model.FieldType

/* Words the code stores or passes around in English, in the language of the screen. Nothing stored changes. */

/** The app's own folders; null = a name the person or a website gave, which is shown as it is. */
@StringRes
internal fun appFolderRes(path: String): Int? {
    val parts = path.split('/')
    return when {
        parts.size == 1 -> when (parts[0]) {
            "Social" -> R.string.folder_app_social
            "Shopping" -> R.string.folder_app_shopping
            "Websites" -> R.string.folder_app_websites
            "Maps" -> R.string.folder_app_maps
            "Phone numbers" -> R.string.folder_app_phones
            "Emails" -> R.string.folder_app_emails
            "Files" -> R.string.folder_app_files
            else -> null
        }
        path == "Shopping/Products" -> R.string.folder_app_products
        parts.size == 3 && parts[0] == "Social" -> when (parts[2]) {
            "Reels" -> R.string.folder_app_reels
            "Users" -> R.string.folder_app_users
            "Channels" -> R.string.folder_app_channels
            else -> null
        }
        else -> null
    }
}

/** The name of the folder at [path]. */
@Composable
fun shownFolderName(path: String, name: String = path.substringAfterLast('/')): String =
    appFolderRes(path)?.let { stringResource(it) } ?: name

/** The whole path, name by name. */
@Composable
fun shownFolderPath(path: String): String {
    val parts = path.split('/')
    return parts.indices.map { shownFolderName(parts.take(it + 1).joinToString("/"), parts[it]) }.joinToString("/")
}

/** The extra line a company's consent question carries. A company without a translation keeps its own words. */
@StringRes
fun consentNoteRes(choice: AiKeyChoice): Int? = if (choice.consentNote != null && choice.id == "gemini") R.string.ai_note_gemini else null

@StringRes
fun fieldTypeRes(type: FieldType): Int = when (type) {
    FieldType.NAME -> R.string.field_name
    FieldType.FIRST_NAME -> R.string.field_first_name
    FieldType.LAST_NAME -> R.string.field_last_name
    FieldType.EMAIL -> R.string.field_email
    FieldType.PHONE -> R.string.field_phone
    FieldType.ADDRESS -> R.string.field_address
    FieldType.CITY -> R.string.field_city
    FieldType.STATE -> R.string.field_state
    FieldType.ZIP -> R.string.field_zip
    FieldType.COUNTRY -> R.string.field_country
    FieldType.COMPANY -> R.string.field_company
    FieldType.TEXT -> R.string.field_text
}

/** A detail still under its ready-made English label is shown translated; the person's own label stays. */
@Composable
fun shownLabel(label: String): String =
    FieldType.entries.firstOrNull { it != FieldType.TEXT && it.label == label }?.let { stringResource(fieldTypeRes(it)) } ?: label
