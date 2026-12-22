package com.stashista.core.ui.filter

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.designsystem.tabular
import com.stashista.core.model.shelf.Choice
import com.stashista.core.model.shelf.Facet
import com.stashista.core.model.shelf.ShelfSort
import com.stashista.core.ui.R

/*
 * The insides of the sort and filter sheets (design picture 10). Each is a plain composable; a sheet holds it.
 */

@StringRes
fun sortName(sort: ShelfSort): Int = when (sort) {
    ShelfSort.NEWEST -> R.string.filter_sort_newest
    ShelfSort.OLDEST -> R.string.filter_sort_oldest
    ShelfSort.LONGEST -> R.string.filter_sort_longest
    ShelfSort.SHORTEST -> R.string.filter_sort_shortest
    ShelfSort.PRICE_LOW -> R.string.filter_sort_price_low
    ShelfSort.PRICE_HIGH -> R.string.filter_sort_price_high
    ShelfSort.NAME -> R.string.filter_sort_name
    ShelfSort.SITE -> R.string.filter_sort_site
}

@StringRes
fun facetName(facet: Facet): Int = when (facet) {
    Facet.APP -> R.string.filter_app
    Facet.CREATOR -> R.string.filter_creator
    Facet.TAGS -> R.string.filter_tags
    Facet.LENGTH -> R.string.filter_length
    Facet.SHOP -> R.string.filter_shop
    Facet.TYPE -> R.string.filter_type
    Facet.BRAND -> R.string.filter_brand
    Facet.OCCASION -> R.string.filter_occasion
    Facet.MORE_TAGS -> R.string.filter_more_tags
    Facet.STOCK -> R.string.filter_stock
}

/** "Sort by": one choice. The sheet closes on [onChoose]. */
@Composable
fun SortChoices(options: List<ShelfSort>, chosen: ShelfSort, onChoose: (ShelfSort) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(bottom = Sizes.sheetBottom)) {
        SheetTitle(stringResource(R.string.filter_sort_by))
        LazyColumn {
            items(options) { sort ->
                val on = sort == chosen
                ChoiceRow(on, Modifier.selectable(on, role = Role.RadioButton) { onChoose(sort) }) {
                    Mark(on, box = false)
                    ChoiceName(stringResource(sortName(sort)), on, Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * One filter: tick boxes, how many each choice gives, and the "Show 8 items" button, which stays at the bottom.
 * [shown] is the size of the list as filtered now; [videos] words the button for the Videos list.
 */
@Composable
fun FilterChoices(
    facet: Facet,
    choices: List<Choice>,
    picked: Set<String>,
    onToggle: (String) -> Unit,
    shown: Int,
    onShow: () -> Unit,
    modifier: Modifier = Modifier,
    videos: Boolean = false,
) {
    Column(modifier.fillMaxWidth()) {
        SheetTitle(stringResource(facetName(facet)))
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(choices, key = { it.value }) { choice ->
                val on = choice.value in picked
                ChoiceRow(on, Modifier.toggleable(on, role = Role.Checkbox) { onToggle(choice.value) }) {
                    Mark(on, box = true)
                    ChoiceName(choice.value, on, Modifier.weight(1f))
                    Text(
                        choice.count.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal).tabular(),
                        color = StashistaTheme.colors.text2,
                    )
                }
            }
        }
        BigButton(
            pluralStringResource(if (videos) R.plurals.filter_show_videos else R.plurals.filter_show_items, shown, shown),
            onShow,
            Modifier.padding(start = Spacing.xxl, end = Spacing.xxl, top = 10.dp, bottom = Sizes.sheetBottom),
        )
    }
}

/** For the list's heading, while anything is filtered. */
@Composable
fun ClearAllButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.heightIn(min = Spacing.touchTarget).clip(StashistaTheme.shapes.filter)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = Spacing.s),
        contentAlignment = Alignment.Center,
    ) {
        Text(stringResource(R.string.filter_clear_all), style = MaterialTheme.typography.labelMedium, color = StashistaTheme.colors.primary)
    }
}

@Composable
internal fun SheetTitle(text: String) {
    Text(
        text,
        Modifier.padding(start = 23.dp, end = 23.dp, top = Sizes.sheetTop, bottom = Spacing.s).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = StashistaTheme.colors.text,
    )
}

@Composable
internal fun BigButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = StashistaTheme.colors
    Box(
        modifier.fillMaxWidth().heightIn(min = Sizes.button).clip(StashistaTheme.shapes.button).background(colors.action)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = Spacing.l, vertical = Spacing.s),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = colors.onAction, textAlign = TextAlign.Center)
    }
}

/** A chosen row is yellow, bold and ticked, so colour is never the only sign. */
@Composable
private fun ChoiceRow(chosen: Boolean, clicks: Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 11.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(if (chosen) Modifier.background(StashistaTheme.colors.container) else Modifier)
            .then(clicks)
            .heightIn(min = Sizes.choiceRow)
            .padding(horizontal = Spacing.m, vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun ChoiceName(text: String, chosen: Boolean, modifier: Modifier) {
    Text(
        text,
        modifier,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal),
        color = StashistaTheme.colors.text,
    )
}

/** A tick box, or for one-of-many just the tick. */
@Composable
private fun Mark(on: Boolean, box: Boolean) {
    val colors = StashistaTheme.colors
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier.size(20.dp).then(
            if (!box) {
                Modifier
            } else {
                Modifier
                    .then(if (on) Modifier.background(colors.action, shape) else Modifier)
                    .border(2.dp, if (on) colors.primary else colors.outline, shape)
            },
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Icon(StashistaIcons.Check, null, Modifier.size(16.dp), tint = if (box) colors.onAction else colors.primary)
    }
}
