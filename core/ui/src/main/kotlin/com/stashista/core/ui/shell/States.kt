package com.stashista.core.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme

/**
 * Empty, no match and error: a title, a sentence and a button. [more] adds further buttons ("7 found in Shopping").
 * Screens with a `Load` use `LoadContent`, `EmptyState` and `ErrorState`, which draw this.
 *
 * @param announce read the message when it appears (errors).
 */
@Composable
fun StateMessage(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    announce: Boolean = false,
    more: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = StashistaTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xxxl, vertical = 40.dp)
            .then(if (announce) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterVertically),
    ) {
        Text(
            title,
            Modifier.semantics { heading() },
            color = colors.text,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text(body, color = colors.text2, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        if (actionLabel != null) PrimaryButton(actionLabel, onAction, Modifier.padding(top = Spacing.s))
        more()
    }
}
