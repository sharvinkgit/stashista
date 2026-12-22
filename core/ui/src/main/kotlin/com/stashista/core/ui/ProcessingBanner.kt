package com.stashista.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.stashista.core.model.ProcessingNotice

/** "Already saved" shows this much of a title (PARITY A13). */
const val TITLE_CUT = 60

/** What the waiting strip and the screens say after a run of the queue (PARITY A20). */
@Composable
internal fun noticeText(notice: ProcessingNotice): String = when (notice) {
    is ProcessingNotice.Done -> when {
        notice.stillWaiting > 0 -> stringResource(R.string.banner_done_partial, notice.saved, notice.saved + notice.stillWaiting, notice.stillWaiting)
        notice.saved == 0 -> stringResource(R.string.banner_none)
        else -> pluralStringResource(R.plurals.banner_done, notice.saved, notice.saved)
    }
    is ProcessingNotice.AlreadySaved -> stringResource(R.string.banner_already_saved, notice.title.take(TITLE_CUT))
    is ProcessingNotice.Stopped -> stringResource(R.string.banner_stopped, failureText(notice.reason))
}
