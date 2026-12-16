package com.stashista.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.stashista.core.model.ImportError

/**
 * What to tell the user when a received link or file cannot be opened (SECURITY_PLAN 2.2 and 3.3). [forFile] picks the
 * file wording; the default is the link wording. The only place an [ImportError] becomes words.
 */
@Composable
fun ImportError.text(forFile: Boolean = false): String = stringResource(textRes(forFile))

internal fun ImportError.textRes(forFile: Boolean): Int = if (forFile) when (this) {
    ImportError.NOT_OURS -> R.string.import_file_not_ours
    ImportError.IS_A_BACKUP -> R.string.import_file_backup
    ImportError.NEWER_VERSION -> R.string.import_file_newer
    ImportError.TOO_LARGE -> R.string.import_file_too_large
    ImportError.DAMAGED -> R.string.import_file_damaged
    ImportError.NOTHING_USABLE -> R.string.import_file_nothing
    ImportError.BAD_ADDRESS -> R.string.import_link_bad_address
} else when (this) {
    ImportError.NOT_OURS -> R.string.import_link_not_ours
    ImportError.IS_A_BACKUP -> R.string.import_file_backup
    ImportError.NEWER_VERSION -> R.string.import_link_newer
    ImportError.TOO_LARGE -> R.string.import_link_too_large
    ImportError.DAMAGED -> R.string.import_link_damaged
    ImportError.NOTHING_USABLE -> R.string.import_link_nothing
    ImportError.BAD_ADDRESS -> R.string.import_link_bad_address
}
