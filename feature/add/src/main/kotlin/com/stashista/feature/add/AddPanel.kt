// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.feature.add

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Sizes
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Failure
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkKind
import com.stashista.core.model.SiteNames
import com.stashista.core.model.UrlUtils
import com.stashista.core.model.shelf.Shelf
import com.stashista.core.model.shelf.Shelves
import com.stashista.core.ui.LinkImage
import com.stashista.core.ui.shell.AppTextField
import com.stashista.core.ui.shell.IconTouch
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.ToastHost
import com.stashista.core.ui.shell.ToastMessage
import com.stashista.core.ui.R as UiR
import com.stashista.core.ui.shell.shortWindow

internal enum class Type(val label: Int, val icon: ImageVector) {
    VIDEO(R.string.add_type_video, StashistaIcons.YouTube),
    PRODUCT(R.string.add_type_product, StashistaIcons.Products),
    WEBSITE(R.string.add_type_website, StashistaIcons.Websites),
    MAP(R.string.add_type_map, StashistaIcons.Place),
    PHONE(R.string.add_type_phone, StashistaIcons.Phone),
    EMAIL(R.string.add_type_email, StashistaIcons.Mail),
    FILE(R.string.add_type_file, StashistaIcons.File),
}

internal class AddActions(
    val close: () -> Unit = {},
    val type: (String) -> Unit = {},
    val paste: () -> Unit = {},
    val chooseType: (Type) -> Unit = {},
    val changeType: () -> Unit = {},
    val howToShare: () -> Unit = {},
    val field: (Field, String) -> Unit = { _, _ -> },
    val leaveOut: (Int) -> Unit = {},
    val toggleTag: (String) -> Unit = {},
    val addTag: (String) -> Unit = {},
    val save: () -> Unit = {},
    val seeIt: (Shelf, Long) -> Unit = { _, _ -> },
    val another: () -> Unit = {},
    val undo: () -> Unit = {},
)

private val SIDE = 18.dp

/** Heading with Close, a scrolling middle and a button that stays at the bottom, above the keyboard. */
@Composable
private fun SheetFrame(
    title: String,
    onClose: () -> Unit,
    footer: (@Composable () -> Unit)?,
    toast: ToastMessage? = null,
    onToastDone: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val colors = StashistaTheme.colors
    // On its side with the keyboard open there is room for little: then everything scrolls, the button too.
    val short = shortWindow()
    Box {
        Column(
            Modifier.fillMaxWidth().imePadding().semantics { paneTitle = title }
                .then(if (short) Modifier.verticalScroll(rememberScrollState()) else Modifier),
        ) {
            Row(
                Modifier.padding(start = SIDE, end = Sizes.chipGap, top = Spacing.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    Modifier.weight(1f).semantics { heading() },
                    color = colors.text,
                    style = MaterialTheme.typography.titleSmall,
                )
                IconTouch(StashistaIcons.Close, stringResource(UiR.string.shell_close), onClose)
            }
            Column(
                (if (short) Modifier else Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()))
                    .padding(start = SIDE, end = SIDE, top = 2.dp, bottom = if (footer == null) Sizes.sheetBottom else Spacing.s),
            ) { content() }
            if (footer != null) {
                HorizontalDivider(color = colors.line)
                Box(Modifier.padding(start = SIDE, end = SIDE, top = 10.dp, bottom = if (short) 10.dp else 30.dp)) { footer() }
            }
        }
        ToastHost(toast, onToastDone, Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.l))
    }
}

@Composable
internal fun AddPanel(
    form: AddForm,
    landed: Pair<LinkItem, Int>?,
    peeking: Boolean,
    busy: Boolean,
    actions: AddActions,
    toast: ToastMessage? = null,
    onToastDone: () -> Unit = {},
) {
    val step = form.step
    val entry = form.items.firstOrNull()
    val footer: (@Composable () -> Unit)? = if (step != Step.Recognised && step != Step.Several) null else {
        {
            val label = when {
                step == Step.Several -> pluralStringResource(R.plurals.add_save_things, form.items.size, form.items.size)
                entry!!.duplicate != null -> stringResource(R.string.add_save_again)
                else -> stringResource(R.string.add_save_to, shelfName(entry.shelf))
            }
            PrimaryButton(label, actions.save, Modifier.fillMaxWidth(), enabled = !busy)
        }
    }
    val title = stringResource(R.string.add_title, stringResource(UiR.string.app_name))
    SheetFrame(title, actions.close, footer, toast, onToastDone) {
        val done = form.done
        if (done != null) {
            SavedStep(done, landed, busy, actions)
            return@SheetFrame
        }
        if (!form.manual) PasteBox(form, actions)
        Spacer(Modifier.height(Spacing.m))
        when (step) {
            Step.Empty -> {
                Label(stringResource(R.string.add_choose_what))
                TypeGrid(Type.entries, null, actions.chooseType)
                ShareTip(actions.howToShare)
            }
            Step.Unknown -> {
                Label(stringResource(R.string.add_what_is_this))
                TypeGrid(Type.entries, null, actions.chooseType)
            }
            Step.Recognised -> Recognised(form, entry!!, peeking, actions)
            Step.Several -> Several(form, actions)
            Step.Saved -> Unit
        }
        if (step != Step.Recognised && form.error != null) ErrorText(errorText(form.error, null))
    }
}

@Composable
internal fun EditPanel(
    form: EditForm?,
    gone: Boolean,
    onClose: () -> Unit,
    onField: (Field, String) -> Unit,
    onToggle: (String) -> Unit,
    onAddTag: (String) -> Unit,
    onSave: () -> Unit,
) {
    val footer: (@Composable () -> Unit)? = if (form == null) null else {
        { PrimaryButton(stringResource(R.string.add_save_changes), onSave, Modifier.fillMaxWidth()) }
    }
    SheetFrame(stringResource(R.string.add_edit_title), onClose, footer) {
        if (gone) {
            ErrorText(stringResource(R.string.add_gone))
            return@SheetFrame
        }
        if (form == null) return@SheetFrame
        val detailError = form.error?.takeIf { it == Failure.INVALID_LINK || it == Failure.ALREADY_EXISTS }
        ItemCard(form.entry, peeking = false, onChange = null, onField, detailError?.let { errorText(it, form.entry.kind) })
        TagArea(form.tags, onToggle, onAddTag)
        if (form.error != null && (detailError == null || !form.entry.hasDetail)) ErrorText(errorText(form.error, form.entry.kind))
    }
}

@Composable
private fun PasteBox(form: AddForm, actions: AddActions) {
    val hint = stringResource(
        when (form.hint) {
            Hint.VIDEO -> R.string.add_paste_video
            Hint.PRODUCT -> R.string.add_paste_product
            Hint.WEBSITE -> R.string.add_paste_website
            null -> R.string.add_paste_hint
        },
    )
    val spoken = if (form.text.isEmpty()) hint else "$hint: ${form.text.take(200)}"
    AppTextField(
        form.text,
        actions.type,
        Modifier.heightIn(max = 130.dp).semantics { contentDescription = spoken },
        placeholder = hint,
        singleLine = false,
        trailing = {
            if (form.text.isEmpty()) {
                PrimaryButton(stringResource(R.string.add_paste), actions.paste, icon = StashistaIcons.Paste, small = true)
            } else {
                OutlineButton(stringResource(R.string.add_clear), { actions.type("") }, icon = StashistaIcons.Close, small = true, soft = true)
            }
        },
    )
}

@Composable
private fun Label(text: String, right: String? = null) {
    val colors = StashistaTheme.colors
    Row(Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 2.dp, bottom = 7.dp)) {
        Text(
            text,
            Modifier.weight(1f).semantics { heading() },
            color = colors.text2,
            style = MaterialTheme.typography.labelLarge,
        )
        if (right != null) Text(right, color = colors.text2, style = MaterialTheme.typography.bodySmall)
    }
}

/** Four across; fewer when the text is large or the window is narrow. */
@Composable
private fun TypeGrid(types: List<Type>, chosen: Type?, onChoose: (Type) -> Unit) {
    val colors = StashistaTheme.colors
    val scale = LocalDensity.current.fontScale
    val shape = RoundedCornerShape(14.dp)
    BoxWithConstraints {
        val columns = (maxWidth / (78.dp * scale)).toInt().coerceIn(2, 4)
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            types.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    row.forEach { type ->
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .heightIn(min = 66.dp)
                                .clip(shape)
                                .background(if (type == chosen) colors.container else colors.surface)
                                .border(1.dp, if (type == chosen) colors.primary else colors.line, shape)
                                .clickable(role = Role.Button) { onChoose(type) }
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                        ) {
                            Icon(type.icon, null, Modifier.size(Sizes.rowIcon), tint = colors.primary)
                            Text(stringResource(type.label), color = colors.text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun ShareTip(onClick: () -> Unit) {
    val colors = StashistaTheme.colors
    Row(
        Modifier
            .padding(top = 14.dp)
            .fillMaxWidth()
            .clip(StashistaTheme.shapes.button)
            .background(colors.container)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.m, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Icon(StashistaIcons.Share, null, Modifier.size(Sizes.rowIcon), tint = colors.primary)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.add_faster_title), color = colors.onContainer, style = MaterialTheme.typography.labelLarge)
            Text(
                stringResource(R.string.add_faster_body, stringResource(UiR.string.app_name)),
                color = colors.onContainer,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Icon(StashistaIcons.ChevronRight, null, Modifier.size(Sizes.rowIcon), tint = colors.onContainer)
    }
}

@Composable
private fun Recognised(form: AddForm, entry: Entry, peeking: Boolean, actions: AddActions) {
    val colors = StashistaTheme.colors
    val duplicate = entry.duplicate
    if (duplicate != null) {
        Row(
            Modifier
                .padding(bottom = 10.dp)
                .fillMaxWidth()
                .background(colors.container, StashistaTheme.shapes.button)
                .border(1.5.dp, colors.primary, StashistaTheme.shapes.button)
                .semantics(mergeDescendants = false) { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = Spacing.m, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.add_have_title), color = colors.onContainer, style = MaterialTheme.typography.labelLarge)
                Text(duplicate.title, color = colors.onContainer, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            OutlineButton(stringResource(R.string.add_see_it), { actions.seeIt(entry.shelf, duplicate.id) }, small = true)
        }
    }
    // Change: the types this thing can really become.
    val types = when {
        entry.kind == LinkKind.FILE -> emptyList()
        entry.url == null -> listOf(Type.VIDEO, Type.PRODUCT, Type.WEBSITE, Type.MAP, Type.PHONE, Type.EMAIL).let {
            if (form.manual) it else it.drop(3)
        }
        entry.kind == LinkKind.MAP -> emptyList()
        UrlUtils.socialAppFor(entry.url) != null -> listOf(Type.VIDEO, Type.WEBSITE)
        else -> listOf(Type.PRODUCT, Type.WEBSITE)
    }
    ItemCard(entry, peeking, actions.changeType.takeIf { types.isNotEmpty() && duplicate == null }, actions.field, form.error?.let { errorText(it, entry.kind) })
    if (form.error != null && !entry.hasDetail) ErrorText(errorText(form.error, entry.kind))
    if (entry.url != null && entry.name.isBlank() && !peeking) {
        Text(
            stringResource(R.string.add_no_name),
            Modifier.padding(start = 2.dp, top = 7.dp),
            color = colors.text2,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    if (form.choosingType) {
        Spacer(Modifier.height(Spacing.m))
        Label(stringResource(R.string.add_right_type))
        TypeGrid(types, typeOf(entry), actions.chooseType)
    }
    TagArea(form.tags, actions.toggleTag, actions.addTag)
}

private val Entry.hasDetail: Boolean
    get() = url == null && kind != LinkKind.LINK && kind != LinkKind.FILE

private fun typeOf(entry: Entry): Type = when (entry.kind) {
    LinkKind.MAP -> Type.MAP
    LinkKind.PHONE -> Type.PHONE
    LinkKind.EMAIL -> Type.EMAIL
    LinkKind.FILE -> Type.FILE
    LinkKind.LINK -> when (entry.shelf) {
        Shelf.VIDEOS -> Type.VIDEO
        Shelf.SHOPPING -> Type.PRODUCT
        Shelf.OTHERS -> Type.WEBSITE
    }
}

@Composable
private fun kindLabel(entry: Entry): String {
    val type = typeOf(entry)
    val url = entry.url ?: return stringResource(type.label)
    return when (type) {
        Type.VIDEO -> UrlUtils.socialAppFor(url)?.let { stringResource(R.string.add_app_video, it) } ?: stringResource(type.label)
        Type.PRODUCT -> stringResource(R.string.add_app_product, SiteNames.nameOf(UrlUtils.domainOf(url)))
        else -> stringResource(type.label)
    }
}

/** Kind, picture and the fields of one thing. [onChange] null = the kind is fixed. */
@Composable
private fun ItemCard(entry: Entry, peeking: Boolean, onChange: (() -> Unit)?, onField: (Field, String) -> Unit, detailError: String?) {
    val colors = StashistaTheme.colors
    val shape = RoundedCornerShape(18.dp)
    val reading = stringResource(R.string.add_reading)
    Row(
        Modifier.fillMaxWidth().background(colors.surface, shape).border(1.dp, colors.line, shape).padding(Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Picture(entry, Modifier.size(84.dp).clip(RoundedCornerShape(13.dp)))
            if (peeking) CircularProgressIndicator(Modifier.size(28.dp).semantics { contentDescription = reading }, color = colors.primary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            val change = stringResource(R.string.add_change)
            Row(
                Modifier
                    .then(if (onChange == null) Modifier else Modifier.clickable(onClickLabel = change, role = Role.Button, onClick = onChange))
                    .heightIn(min = if (onChange == null) Sizes.sourceChip else Spacing.touchTarget),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.heightIn(min = Sizes.sourceChip).background(colors.container, RoundedCornerShape(16.dp)).padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(typeOf(entry).icon, null, Modifier.size(Sizes.segmentIcon), tint = colors.primary)
                    Text(kindLabel(entry), color = colors.onContainer, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    if (onChange != null) {
                        Text(change, color = colors.primary, style = MaterialTheme.typography.labelMedium, textDecoration = TextDecoration.Underline)
                    }
                }
            }
            val nameHint = stringResource(
                when (entry.kind) {
                    LinkKind.MAP -> R.string.add_name_place
                    LinkKind.PHONE -> R.string.add_name_phone
                    LinkKind.EMAIL -> R.string.add_name_email
                    LinkKind.FILE -> R.string.add_name_file
                    LinkKind.LINK -> R.string.add_name_hint
                },
            )
            CardField(entry.name, nameHint) { onField(Field.NAME, it) }
            if (entry.hasDetail) {
                val (hint, keyboard) = when (entry.kind) {
                    LinkKind.PHONE -> R.string.add_detail_phone to KeyboardType.Phone
                    LinkKind.EMAIL -> R.string.add_detail_email to KeyboardType.Email
                    else -> R.string.add_detail_place to KeyboardType.Text
                }
                CardField(entry.detail, stringResource(hint), keyboard, detailError) { onField(Field.DETAIL, it) }
            }
            if (entry.kind == LinkKind.LINK && entry.shelf == Shelf.VIDEOS) {
                CardField(entry.creator, stringResource(R.string.add_creator)) { onField(Field.CREATOR, it) }
            }
            if (entry.kind == LinkKind.LINK && entry.shelf == Shelf.SHOPPING) {
                CardField(entry.price, stringResource(R.string.add_price), KeyboardType.Decimal) { onField(Field.PRICE, it) }
                CardField(entry.brand, stringResource(R.string.add_brand)) { onField(Field.BRAND, it) }
            }
        }
    }
}

@Composable
private fun Picture(entry: Entry, modifier: Modifier) {
    val colors = StashistaTheme.colors
    if (entry.image != null) {
        LinkImage(entry.image, entry.url?.let(UrlUtils::domainOf).orEmpty(), modifier, contentScale = ContentScale.Fit)
    } else {
        Box(modifier.background(colors.surfaceHigh), contentAlignment = Alignment.Center) {
            Icon(typeOf(entry).icon, null, Modifier.fillMaxWidth(0.4f).size(34.dp), tint = colors.primary)
        }
    }
}

@Composable
private fun CardField(
    value: String,
    hint: String,
    keyboard: KeyboardType = KeyboardType.Text,
    error: String? = null,
    onValue: (String) -> Unit,
) {
    // The placeholder goes away once something is typed, so TalkBack gets the label with the value.
    val spoken = if (value.isEmpty()) hint else "$hint: $value"
    AppTextField(
        value,
        onValue,
        Modifier.semantics { contentDescription = spoken },
        placeholder = hint,
        error = error,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Done),
    )
}

@Composable
private fun TagArea(tags: Tags, onToggle: (String) -> Unit, onAdd: (String) -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    fun add() {
        onAdd(typed)
        typed = ""
    }
    Spacer(Modifier.height(14.dp))
    Label(stringResource(R.string.add_tags), stringResource(R.string.add_skip))
    TagChips(tags.all, tags.chosen, onToggle)
    Row(
        Modifier.padding(top = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        val hint = stringResource(R.string.add_own_tag)
        AppTextField(
            typed,
            { if (it.endsWith(',')) add() else typed = it.take(MAX_TAG) },
            Modifier.weight(1f).semantics { contentDescription = hint },
            placeholder = hint,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
        )
        OutlineButton(stringResource(R.string.add_add_tag), { add() }, small = true)
    }
}

@Composable
private fun Several(form: AddForm, actions: AddActions) {
    val colors = StashistaTheme.colors
    Label(pluralStringResource(R.plurals.add_links_found, form.items.size, form.items.size), stringResource(R.string.add_same_tags))
    form.items.forEachIndexed { index, item ->
        val name = item.name.ifBlank { SiteNames.nameOf(UrlUtils.domainOf(item.url.orEmpty())) }
        Row(
            Modifier
                .padding(bottom = 7.dp)
                .fillMaxWidth()
                .background(colors.surface, StashistaTheme.shapes.button)
                .border(1.dp, colors.line, StashistaTheme.shapes.button)
                .padding(start = Spacing.s, top = Spacing.xs, bottom = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Picture(item, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
            Column(Modifier.weight(1f)) {
                Text(name, color = colors.text, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(kindLabel(item), color = colors.text2, style = MaterialTheme.typography.bodySmall)
            }
            IconTouch(StashistaIcons.Close, stringResource(R.string.add_leave_out, name), { actions.leaveOut(index) })
        }
    }
    TagArea(form.tags, actions.toggleTag, actions.addTag)
}

@Composable
private fun SavedStep(done: Done, landed: Pair<LinkItem, Int>?, busy: Boolean, actions: AddActions) {
    val colors = StashistaTheme.colors
    val title = when {
        done.added == 0 -> stringResource(if (done.already > 1) R.string.add_have_all else R.string.add_have_title)
        done.added == 1 && done.already == 0 && done.failed == 0 -> stringResource(R.string.add_done_title)
        else -> pluralStringResource(R.plurals.add_done_many, done.added, done.added)
    }
    val lines = buildList {
        if (done.added == 1) {
            val shelf = landed?.first?.let { Shelves.of(it) }
            add(
                if (landed != null && shelf != null) {
                    stringResource(R.string.add_done_count, landed.first.title, landed.second, shelfName(shelf))
                } else {
                    stringResource(R.string.add_done_later)
                },
            )
        }
        if (done.added > 0 && done.already > 0) add(pluralStringResource(R.plurals.add_done_already, done.already, done.already))
        if (done.failed > 0) add(pluralStringResource(R.plurals.add_done_failed, done.failed, done.failed))
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 52.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SavedMark(
            thumbnail = if (done.added == 0) null else ({ SavedThumbnail(done, landed?.first?.domain.orEmpty()) }),
        )
        Text(
            title,
            Modifier.padding(top = Spacing.m).semantics { heading() },
            color = colors.text,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        lines.forEach { Text(it, color = colors.textSoft, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
        Spacer(Modifier.height(14.dp))
        if (landed != null) {
            val shelf = Shelves.of(landed.first) ?: done.shelf
            PrimaryButton(stringResource(R.string.add_see_it), { actions.seeIt(shelf, landed.first.id) }, Modifier.fillMaxWidth())
        }
        Row(Modifier.padding(top = Spacing.s), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            TextAction(stringResource(R.string.add_another), actions.another)
            if (done.undo.isNotEmpty()) TextAction(stringResource(R.string.add_undo), actions.undo, enabled = !busy)
        }
    }
}

/** What falls into the tree: the picture, or the shelf's icon when there is none. */
@Composable
private fun SavedThumbnail(done: Done, domain: String) {
    val colors = StashistaTheme.colors
    if (done.image != null) {
        LinkImage(done.image, domain)
    } else {
        val type = when (done.shelf) {
            Shelf.VIDEOS -> Type.VIDEO
            Shelf.SHOPPING -> Type.PRODUCT
            Shelf.OTHERS -> Type.WEBSITE
        }
        Box(Modifier.background(colors.surfaceHigh), contentAlignment = Alignment.Center) {
            Icon(type.icon, null, Modifier.size(28.dp), tint = colors.primary)
        }
    }
}

@Composable
private fun TextAction(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    Box(
        Modifier
            .heightIn(min = Spacing.touchTarget)
            .clip(StashistaTheme.shapes.button)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.l),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = StashistaTheme.colors.primary, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun shelfName(shelf: Shelf): String = stringResource(
    when (shelf) {
        Shelf.VIDEOS -> R.string.add_videos
        Shelf.SHOPPING -> R.string.add_shopping
        Shelf.OTHERS -> R.string.add_others
    },
)

@Composable
private fun errorText(failure: Failure, kind: LinkKind?): String = stringResource(
    when (failure) {
        Failure.INVALID_LINK -> when (kind) {
            LinkKind.PHONE -> R.string.add_bad_phone
            LinkKind.EMAIL -> R.string.add_bad_email
            LinkKind.MAP -> R.string.add_bad_place
            else -> R.string.add_bad_link
        }
        Failure.ALREADY_EXISTS -> R.string.add_exists
        Failure.TOO_LARGE -> R.string.add_too_large
        Failure.STORAGE_FULL -> R.string.add_no_room
        Failure.NOT_FOUND -> R.string.add_gone
        else -> R.string.add_save_failed
    },
)

@Composable
private fun ErrorText(text: String) {
    Text(
        text,
        Modifier.padding(top = Spacing.s).semantics { liveRegion = LiveRegionMode.Polite },
        color = StashistaTheme.colors.error,
        style = MaterialTheme.typography.bodySmall,
    )
}
