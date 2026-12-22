package com.stashista.feature.you

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppSettings
import com.stashista.core.ui.avatar.UserAvatar
import com.stashista.core.ui.avatar.avatarRecipeOf
import com.stashista.core.ui.shell.TitleBar

/** A title bar (when [title] is given) over a scrolling column no wider than 600 dp. */
@Composable
internal fun Page(
    title: String?,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxSize().background(StashistaTheme.colors.background)
            .windowInsetsPadding(WindowInsets.statusBars).imePadding(),
    ) {
        if (title != null) TitleBar(title, onBack, actions = actions)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = Spacing.screenEdge).padding(bottom = 40.dp),
                content = content,
            )
        }
    }
}

/** The person's picture, decoration only: the name is always written beside it. */
@Composable
internal fun Picture(settings: AppSettings, size: Dp) {
    val colors = StashistaTheme.colors
    Box(Modifier.clearAndSetSemantics {}) {
        if (settings.username == null && settings.photoFile == null && settings.avatar == null) {
            Box(Modifier.size(size).clip(CircleShape).background(colors.container), contentAlignment = Alignment.Center) {
                Icon(StashistaIcons.Person, null, Modifier.size(size / 2), tint = colors.primary)
            }
        } else {
            UserAvatar(settings.photoFile, avatarRecipeOf(settings.avatar), settings.username.orEmpty(), size)
        }
    }
}
