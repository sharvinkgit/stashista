package com.stashista.core.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.ui.R

/** The search field: drawn 38 dp high, 48 dp to the finger. [hint] shows, and is read, while it is empty. */
@Composable
fun SearchField(query: String, onQueryChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    val colors = StashistaTheme.colors
    val focus = LocalFocusManager.current
    val style = MaterialTheme.typography.bodySmall
    BasicTextField(
        query,
        onQueryChange,
        modifier.fillMaxWidth().padding(horizontal = Spacing.screenEdge),
        singleLine = true,
        textStyle = style.copy(color = colors.text),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    ) { field ->
        // 48 dp of field, 38 dp of it drawn.
        Box(Modifier.heightIn(min = Spacing.touchTarget), contentAlignment = Alignment.Center) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Sizes.searchField)
                    .background(colors.surface, StashistaTheme.shapes.field)
                    .border(Sizes.fieldLine, colors.outline, StashistaTheme.shapes.field)
                    .padding(start = Sizes.searchPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Sizes.chipGap),
            ) {
                Icon(StashistaIcons.Search, null, Modifier.size(Sizes.searchIcon), tint = colors.text2)
                Box(Modifier.weight(1f).padding(vertical = 4.dp)) {
                    if (query.isEmpty()) Text(hint, color = colors.text2, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    field()
                }
                if (query.isNotEmpty()) {
                    val clear = stringResource(R.string.shell_clear_search)
                    Box(
                        Modifier.size(Sizes.searchField).clip(StashistaTheme.shapes.field)
                            .clickable(onClickLabel = clear, role = Role.Button) { onQueryChange("") },
                        contentAlignment = Alignment.Center,
                    ) { Icon(StashistaIcons.Close, clear, Modifier.size(Sizes.segmentIcon), tint = colors.text2) }
                }
            }
        }
    }
}
