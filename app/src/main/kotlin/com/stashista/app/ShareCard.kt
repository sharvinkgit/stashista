package com.stashista.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Motion
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaLogo
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.ThevaFixed
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.feature.add.TagChips
import com.stashista.core.ui.R as UiR
import com.stashista.feature.add.R as AddR

/** The share card at the bottom of a see-through page; a tap beside it closes it. [locked] = nothing about the library: no names, no tags, and what was there already looks like new. */
@Composable
internal fun ShareCardScreen(
    share: Share,
    locked: Boolean,
    onToggle: (String) -> Unit,
    onClose: () -> Unit,
    extras: Int = 0,
    onAnswer: (Boolean) -> Unit = {},
) {
    val shown = remember { MutableTransitionState(false) }.apply { targetState = true }
    val rise = with(LocalDensity.current) { Motion.SheetRise.roundToPx() }
    AnimatedVisibility(shown, enter = fadeIn(Motion.spec(Motion.SHARE_CARD_IN))) {
        Box(
            Modifier.fillMaxSize().background(ThevaFixed.scrim).pointerInput(Unit) { detectTapGestures { onClose() } }
                .safeDrawingPadding().padding(10.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Card(
                share, locked, onToggle, onClose, extras, onAnswer,
                Modifier.animateEnterExit(enter = slideInVertically(Motion.spec(Motion.SHARE_CARD_IN)) { rise }),
            )
        }
    }
}

@Composable
private fun Card(
    share: Share,
    locked: Boolean,
    onToggle: (String) -> Unit,
    onClose: () -> Unit,
    extras: Int,
    onAnswer: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val colors = StashistaTheme.colors
    val app = stringResource(UiR.string.app_name)
    val title = when (share.step) {
        ShareStep.SAVING, ShareStep.OPEN -> stringResource(R.string.incoming_saving)
        ShareStep.SAVED -> stringResource(R.string.card_saved, app)
        ShareStep.HAVE -> if (locked) stringResource(R.string.card_saved, app) else stringResource(AddR.string.add_have_title)
        ShareStep.NO_LINK -> stringResource(R.string.incoming_no_link)
        ShareStep.FAILED -> stringResource(share.problem)
        ShareStep.UPDATE -> stringResource(R.string.too_new_title, app)
    }
    val safe = share.step == ShareStep.SAVED || share.step == ShareStep.HAVE
    Column(
        modifier
            .widthIn(max = Sizes.sheetMaxWidth)
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(colors.background)
            .pointerInput(Unit) { detectTapGestures { } } // a tap on the card itself must not close it
            .semantics { paneTitle = title } // TalkBack reads it when the card comes and when it changes
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            StashistaLogo(Modifier.size(42.dp).clip(MaterialTheme.shapes.small))
            Column(Modifier.weight(1f)) {
                Text(title, Modifier.semantics { heading() }, color = colors.text, style = MaterialTheme.typography.titleMedium)
                if (safe && !locked && share.name.isNotEmpty()) Line(share.name)
                if (safe && share.links > 1) Line(pluralStringResource(R.plurals.card_links, share.links, share.links))
            }
            if (safe) {
                Box(Modifier.size(32.dp).background(colors.okFill, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(StashistaIcons.Check, null, Modifier.size(18.dp), tint = Color.White)
                }
            }
        }
        if (extras > 0) {
            Box(Modifier.padding(top = Spacing.m)) { FloodQuestion(extras, onAnswer) }
            return@Column
        }
        if (!locked && share.tags.isNotEmpty()) {
            Text(
                stringResource(R.string.card_tags),
                Modifier.padding(top = Spacing.m),
                color = colors.textSoft,
                style = MaterialTheme.typography.bodySmall,
            )
            TagChips(share.tags, share.chosen, onToggle)
        }
        PrimaryButton(
            stringResource(if (safe && share.shelf == Shelf.VIDEOS) R.string.card_done_video else R.string.card_done),
            onClose,
            Modifier.padding(top = Spacing.m).fillMaxWidth(),
        )
    }
}

/** Asked once, on the card or in the app, whichever is seen first. The links are already in the waiting queue. */
@Composable
internal fun FloodQuestion(extras: Int, onAnswer: (Boolean) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
    Text(
        pluralStringResource(R.plurals.flood_body, extras, extras),
        color = StashistaTheme.colors.text,
        style = MaterialTheme.typography.bodyMedium,
    )
    PrimaryButton(stringResource(R.string.flood_keep), { onAnswer(true) }, Modifier.fillMaxWidth())
    OutlineButton(stringResource(R.string.flood_drop), { onAnswer(false) }, Modifier.fillMaxWidth())
}

@Composable
private fun Line(text: String) = Text(
    text,
    color = StashistaTheme.colors.text2,
    style = MaterialTheme.typography.bodySmall,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
)
