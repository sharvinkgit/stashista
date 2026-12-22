package com.stashista.core.ui

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.ScaledText
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.tabular
import com.stashista.core.model.CategoryMenu
import com.stashista.core.model.CategoryOption
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkSort

/** Search field: 56 dp, rounded, with a 48 dp clear button once there is text. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val colors = StashistaTheme.colors
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp),
        placeholder = { Text(placeholder, color = colors.text2) },
        leadingIcon = { Icon(StashistaIcons.Search, null, tint = colors.text2) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton({ onValueChange("") }, Modifier.size(Spacing.touchTarget)) {
                    Icon(StashistaIcons.Close, stringResource(R.string.shell_clear_search), tint = colors.text2)
                }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = StashistaTheme.shapes.field,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.surfaceHigh,
            unfocusedContainerColor = colors.surfaceHigh,
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            focusedTextColor = colors.text,
            unfocusedTextColor = colors.text,
            cursorColor = colors.primary,
        ),
    )
}

private val allSorts = LinkSort.entries

fun sortLabel(sort: LinkSort): String = when (sort) {
    LinkSort.NEWEST -> "Newest"
    LinkSort.OLDEST -> "Oldest"
    LinkSort.TITLE -> "Title A to Z"
    LinkSort.DOMAIN -> "Site A to Z"
    LinkSort.PRICE_LOW -> "Price, low to high"
    LinkSort.PRICE_HIGH -> "Price, high to low"
}

/** Button that shows the current sort and opens the menu. Home and Websites pass [options] without the price sorts. */
@Composable
fun SortButton(
    sort: LinkSort,
    onSort: (LinkSort) -> Unit,
    modifier: Modifier = Modifier,
    options: List<LinkSort> = allSorts,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        FilledTonalButton(
            { open = true },
            Modifier.defaultMinSize(minHeight = Spacing.touchTarget).semantics { contentDescription = "Sort, ${sortLabel(sort)}" },
            shape = StashistaTheme.shapes.button,
        ) {
            Icon(StashistaIcons.Sort, null, Modifier.size(18.dp))
            Text(sortLabel(sort), Modifier.padding(start = Spacing.xs), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(open, { open = false }, shape = StashistaTheme.shapes.menu) {
            ScaledText {
                SortMenuContent(sort, options) { onSort(it); open = false }
            }
        }
    }
}

@Composable
fun SortMenuContent(sort: LinkSort, options: List<LinkSort>, onSort: (LinkSort) -> Unit) {
    Column(Modifier.width(MenuWidth)) {
        options.forEach { MenuRow(sortLabel(it), it == sort, { onSort(it) }) }
    }
}

private val MenuWidth = 264.dp

/** Top-right list button. Spoken: "Choose a list, All links selected". */
@Composable
fun CategoryButton(menu: CategoryMenu, onSelect: (CategoryOption) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton({ open = true }, Modifier.size(Spacing.touchTarget)) {
            Icon(StashistaIcons.List, "Choose a list, ${menu.selectedLabel()} selected", tint = StashistaTheme.colors.text)
        }
        DropdownMenu(open, { open = false }, shape = StashistaTheme.shapes.menu) {
            ScaledText {
                CategoryMenuContent(menu) { onSelect(it); open = false }
            }
        }
    }
}

/**
 * The menu: rows of 48 dp, count at the right, check on the current row, groups "Social apps" and "Folders"
 * under lines. Rows with zero links are left out. The producer includes an option with key "all" first.
 */
@Composable
fun CategoryMenuContent(menu: CategoryMenu, onSelect: (CategoryOption) -> Unit) {
    val shown = menu.options.filter { it.count > 0 || it.key == "all" || it.key == menu.selectedKey }
    val top = shown.filter { it.folderPath == null }
    val social = shown.filter { it.folderPath.isUnder(FolderNormalizer.ROOT_SOCIAL) }
    val folders = shown.filter { it.folderPath != null && !it.folderPath.isUnder(FolderNormalizer.ROOT_SOCIAL) }
    Column(Modifier.width(MenuWidth)) {
        @Composable
        fun group(title: String, list: List<CategoryOption>) {
            if (list.isEmpty()) return
            HorizontalDivider(color = StashistaTheme.colors.line)
            Text(
                title,
                Modifier.padding(horizontal = Spacing.l, vertical = Spacing.xs),
                style = MaterialTheme.typography.labelMedium,
                color = StashistaTheme.colors.text2,
            )
            list.forEach { MenuRow(it.label, it.key == menu.selectedKey, { onSelect(it) }, it.count, it.indent) }
        }
        top.forEach { MenuRow(it.label, it.key == menu.selectedKey, { onSelect(it) }, it.count, it.indent) }
        group("Social apps", social)
        group("Folders", folders)
    }
}

private fun String?.isUnder(root: String) = this != null && (this == root || startsWith("$root/"))

private fun CategoryMenu.selectedLabel(): String = options.firstOrNull { it.key == selectedKey }?.label ?: "All links"

@Composable
internal fun MenuRow(label: String, selected: Boolean, onClick: () -> Unit, count: Int? = null, indent: Int = 0) {
    val colors = StashistaTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = Spacing.touchTarget)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(start = Spacing.l + 16.dp * indent, end = Spacing.l, top = Spacing.xs, bottom = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(Spacing.icon)) {
            if (selected) Icon(StashistaIcons.Check, null, tint = colors.primary)
        }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (count != null) Text(count.toString(), style = MaterialTheme.typography.bodySmall.tabular(), color = colors.text2)
    }
}

/** The current selection next to the title: "All links" or the chosen app or folder. It shortens before the title does. */
@Composable
fun SelectionChip(menu: CategoryMenu, modifier: Modifier = Modifier) {
    val colors = StashistaTheme.colors
    Text(
        menu.selectedLabel(),
        modifier.clip(StashistaTheme.shapes.button).background(colors.container).padding(Spacing.s, Spacing.xs),
        style = MaterialTheme.typography.labelLarge,
        color = colors.onContainer,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
