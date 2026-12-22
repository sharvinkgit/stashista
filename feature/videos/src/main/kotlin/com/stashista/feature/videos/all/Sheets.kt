package com.stashista.feature.videos.all

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.ThevaFixed
import com.stashista.core.designsystem.ScaledText

/**
 * A sheet for the insides from `core.ui.filter`, which draw their own title and scroll by themselves. `AppSheet`
 * adds both, so those cannot go inside it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    ModalBottomSheet(
        onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = Sizes.sheetMaxWidth,
        shape = StashistaTheme.shapes.sheet,
        containerColor = StashistaTheme.colors.background,
        contentColor = StashistaTheme.colors.text,
        scrimColor = ThevaFixed.scrim,
        dragHandle = null,
    ) {
        ScaledText { Box(Modifier.heightIn(max = window * Sizes.SHEET_HEIGHT)) { content() } }
    }
}
