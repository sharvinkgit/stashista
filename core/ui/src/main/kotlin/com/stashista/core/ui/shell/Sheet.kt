package com.stashista.core.ui.shell

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.ThevaFixed
import com.stashista.core.ui.R

/**
 * The bottom sheet: page colour, round top, no handle, at most [maxHeight] of the window and 480 dp wide.
 * The app's text size is already applied to [content]; do not wrap it in `ScaledText` again.
 *
 * @param maxHeight [Sizes.SHEET_HEIGHT], or [Sizes.ADD_SHEET_HEIGHT] for Add.
 */
@Composable
fun AppSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxHeight: Float = Sizes.SHEET_HEIGHT,
    content: @Composable ColumnScope.() -> Unit,
) = PlainSheet(onDismiss, modifier, maxHeight) { SheetPanel(title, onDismiss, content = content) }

/**
 * The sheet's window alone, for content that brings its own heading and scrolling, such as
 * [com.stashista.core.ui.filter.FilterChoices].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlainSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxHeight: Float = Sizes.SHEET_HEIGHT,
    content: @Composable () -> Unit,
) {
    // Read out here: inside the sheet's window the size is the sheet's own.
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    // Material's own slide is the sheet's entrance; it follows the phone's animator setting but not the in-app switch.
    MaterialTheme(motionScheme = if (StashistaTheme.reduceMotion) StillMotion else MaterialTheme.motionScheme) {
        ModalBottomSheet(
            onDismiss,
            modifier,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            sheetMaxWidth = Sizes.sheetMaxWidth,
            shape = StashistaTheme.shapes.sheet,
            containerColor = StashistaTheme.colors.background,
            contentColor = StashistaTheme.colors.text,
            scrimColor = ThevaFixed.scrim,
            dragHandle = null,
        ) {
            ScaledText { Box(Modifier.heightIn(max = window * maxHeight)) { content() } }
        }
    }
}

private object StillMotion : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}

/** What is inside the sheet; separate so a screenshot can draw it without a window. */
@Composable
internal fun SheetPanel(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .semantics { paneTitle = title }
            .padding(start = Sizes.sheetStart, end = Sizes.sheetStart, top = Sizes.sheetTop),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                Modifier.weight(1f).semantics { heading() },
                color = StashistaTheme.colors.text,
                style = MaterialTheme.typography.titleSmall,
            )
            IconTouch(StashistaIcons.Close, stringResource(R.string.shell_close), onDismiss)
        }
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = Sizes.sheetBottom),
            content = content,
        )
    }
}

/**
 * One choice in a sheet. The chosen one has a soft fill, bold text and a tick.
 *
 * @param selected null for an action (Share, Remove) that is never "chosen".
 */
@Composable
fun SheetChoice(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean? = null,
    danger: Boolean = false,
) {
    val colors = StashistaTheme.colors
    val ink = if (danger) colors.error else colors.text
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.choiceRow)
            .clip(StashistaTheme.shapes.button)
            .then(if (selected == true) Modifier.background(colors.container) else Modifier)
            .then(
                if (selected == null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick)
                },
            )
            .padding(horizontal = Spacing.m, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Sizes.rowGap),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(Sizes.rowIcon), tint = if (danger) colors.error else colors.primary)
        Text(
            label,
            Modifier.weight(1f),
            color = ink,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected == true) FontWeight.SemiBold else null,
        )
        if (selected == true) Icon(StashistaIcons.Check, null, Modifier.size(Sizes.rowIcon), tint = colors.primary)
    }
}
