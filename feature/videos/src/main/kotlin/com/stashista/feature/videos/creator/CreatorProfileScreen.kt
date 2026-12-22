package com.stashista.feature.videos.creator

import com.stashista.core.ui.shownTag
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil3.compose.AsyncImage
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.AppNavigator
import com.stashista.core.model.AppServices
import com.stashista.core.model.LinkItem
import com.stashista.core.model.Load
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.shelf.Shelves
import com.stashista.core.model.shelf.TagNames
import com.stashista.core.ui.LoadContent
import com.stashista.core.ui.active
import com.stashista.core.ui.LocalLinkImageLoader
import com.stashista.core.ui.cards.MediaCard
import com.stashista.core.ui.cards.TopicCircle
import com.stashista.core.ui.cards.cardColumns
import com.stashista.core.ui.cards.cardRows
import com.stashista.core.ui.cards.sourceIcon
import com.stashista.core.ui.menu.ItemMenuHost
import com.stashista.core.ui.menu.ItemSelectionBar
import com.stashista.core.ui.menu.rememberItemMenuState
import com.stashista.core.ui.shell.IconTouch
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.StateMessage
import com.stashista.core.ui.shell.TitleBar
import com.stashista.core.ui.shell.ToastHost
import com.stashista.feature.videos.R
import com.stashista.feature.videos.all.ProblemToast
import java.util.Locale

private const val TOPICS = 10
private const val SAVES_SHOWN = 3

/** One creator: picture, numbers, apps, topics and every saved video (picture 07). */
@Composable
internal fun CreatorProfileScreen(services: AppServices, nav: AppNavigator, creatorId: String) {
    val vm: CreatorProfileViewModel = viewModel(
        key = "creator:$creatorId",
        factory = viewModelFactory { initializer { CreatorProfileViewModel(services, creatorId, createSavedStateHandle()) } },
    )
    val load = vm.person.collectAsStateWithLifecycle().value
    val topic = vm.topic.collectAsStateWithLifecycle().value
    val tab = vm.tab.collectAsStateWithLifecycle().value
    val problem = vm.problem.collectAsStateWithLifecycle().value
    val extras = vm.extras.collectAsStateWithLifecycle().value
    val adding = vm.addSite.collectAsStateWithLifecycle().value
    var sheet by rememberSaveable { mutableStateOf<PageSheet?>(null) }

    val menu = rememberItemMenuState()
    val colors = StashistaTheme.colors
    val person = (load as? Load.Ready)?.value
    val videos = person?.videos.orEmpty()
    val shown = remember(person, tab, topic) {
        videos.filter { link ->
            (tab != 1 || link.seenAt == null) && (tab != 2 || link.favourite) &&
                (topic == null || TagNames.of(link).any { it == topic })
        }
    }
    val topics = remember(person) {
        videos.flatMap { link -> TagNames.of(link).map { it to link } }.groupBy({ it.first }, { it.second })
            .entries.sortedByDescending { it.value.size }.take(TOPICS)
            .map { (tag, links) -> tag to links.firstNotNullOfOrNull { it.imageUrl } }
    }
    BackHandler(menu.selection.active) { menu.clearSelection() }

    Box(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.fillMaxSize()) {
            if (menu.selection.active) {
                ItemSelectionBar(menu, shown)
            } else {
                TitleBar(person?.shownName().orEmpty(), nav::back) {
                    if (person?.creators?.isNotEmpty() == true) {
                        IconTouch(StashistaIcons.More, stringResource(R.string.videos_creator_options), { sheet = PageSheet.MENU })
                    }
                }
            }
            val ready = load as? Load.Ready
            when {
                ready == null -> LoadContent(load, vm::retry, stringResource(R.string.videos_creator_error), { false }, {}) {}
                person == null -> StateMessage(
                    stringResource(R.string.videos_creator_gone),
                    stringResource(R.string.videos_creator_gone_body),
                )
                else -> BoxWithConstraints(Modifier.weight(1f)) {
                    val columns = cardColumns(maxWidth)
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Spacing.xxxl)) {
                        item(key = "top") {
                            Top(person, topics.map { it.first }, vm) {
                                if (person.creators.isNotEmpty()) Websites(extras.sites, vm)
                            }
                        }
                        extras.question?.let { match ->
                            item(key = "question") { QuestionCard(match) { vm.answer(match, it) } }
                        }
                        if (topics.isNotEmpty()) {
                            item(key = "topics") {
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                                        .padding(start = 18.dp, end = 18.dp, top = Spacing.l, bottom = Spacing.xs),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    topics.forEach { (name, picture) ->
                                        TopicCircle(shownTag(name), picture, chosen = topic == name, { vm.setTopic(name.takeIf { topic != name }) })
                                    }
                                }
                            }
                        }
                        stickyHeader(key = "tabs") { Tabs(tab, vm::setTab) }
                        if (shown.isEmpty()) {
                            item(key = "none") {
                                StateMessage(
                                    stringResource(R.string.videos_none_here),
                                    stringResource(if (videos.isEmpty()) R.string.videos_none_saved_body else R.string.videos_none_here_body),
                                )
                            }
                        }
                        cardRows(shown, columns, { it.id }) { link: LinkItem ->
                            MediaCard(
                                link,
                                remember(link) { TagNames.of(link) },
                                onOpen = { if (menu.selection.active) menu.select(link.id) else vm.open(link) },
                                onOptions = { menu.open(link) },
                                onFavourite = { vm.favourite(link) },
                                onTag = { vm.setTopic(it) },
                                selected = link.id in menu.selection.selectedIds,
                            )
                        }
                    }
                }
            }
        }
        ProblemToast(problem, vm::problemShown, Modifier.align(Alignment.BottomCenter))
        ToastHost(menu.toast, menu::toastDone, Modifier.align(Alignment.BottomCenter))
    }
    if (person != null && person.creators.isNotEmpty()) {
        // The creator this page was opened for; joining and new websites go to it.
        val mine = person.creators.find { it.id == creatorId } ?: person.creators.first()
        sheet?.let { PageSheets(it, person, extras.others, { id -> vm.join(mine.id, id) }, vm::separate) { next -> sheet = next } }
        adding?.let { AddSiteSheet(it, { url -> vm.addSite(mine.id, url) }, vm::closeAddSite) }
    }
    ItemMenuHost(menu, onEdit = nav::editItem, onViewCart = nav::openCart, onCreateCollection = { nav.editProfile() })
}

/** Picture, numbers, name, apps, "You save" and the two buttons. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Top(person: Person, topics: List<String>, vm: CreatorProfileViewModel, websites: @Composable () -> Unit) {
    val colors = StashistaTheme.colors
    val name = person.shownName()
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Picture(name, person.picture, person.key != null)
            // At large text the three numbers do not fit side by side; they move to a second line.
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceAround) {
                val videos = person.videos
                Stat(videos.size, pluralStringResource(R.plurals.videos_stat_videos, videos.size))
                Stat(videos.count { it.seenAt == null }, stringResource(R.string.videos_stat_not_watched))
                val favourites = videos.count { it.favourite }
                Stat(favourites, pluralStringResource(R.plurals.videos_stat_favourites, favourites))
            }
        }
        if (person.key == null) {
            Text(
                stringResource(R.string.videos_creator_unknown_help),
                Modifier.padding(top = Spacing.m),
                color = colors.text2,
                style = MaterialTheme.typography.bodyMedium,
            )
            return@Column
        }
        Text(
            name,
            Modifier.padding(top = Spacing.m),
            color = colors.text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        // A handle that only repeats the name says nothing new.
        val handles = person.creators.map { it.handle }.filterNot { it.equals(name, ignoreCase = true) }.distinct()
        if (handles.isNotEmpty()) {
            Text(handles.joinToString(", ") { "@$it" }, color = colors.text2, style = MaterialTheme.typography.bodyMedium)
        }
        val apps = (person.apps + person.creators.map { it.platform }).distinctBy { it.lowercase(Locale.ROOT) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            apps.forEach { app -> App(app, person, vm::openProfile) }
        }
        if (topics.isNotEmpty()) {
            val words = topics.take(SAVES_SHOWN).map { shownTag(it) }
            Text(
                stringResource(R.string.videos_you_save, words.joinToString(", ")),
                color = colors.text,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        websites()
        val main = apps.firstOrNull() ?: return@Column
        val own = person.creators.find { it.platform.equals(main, true) }?.profileUrl?.takeIf { it.isNotBlank() }
        val more = own ?: searchUrl(main, person.name)
        val profile = own ?: person.creators.firstNotNullOfOrNull { c -> c.profileUrl.takeIf { it.isNotBlank() } }
        if (more != null || profile != null) {
            Row(Modifier.padding(top = Spacing.m), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                if (more != null) {
                    PrimaryButton(stringResource(R.string.videos_more_on, main), { vm.openProfile(more) }, Modifier.weight(1f))
                }
                if (profile != null) {
                    OutlineButton(
                        stringResource(R.string.videos_share),
                        { vm.shareProfile(profile, person.name) },
                        Modifier.weight(1f),
                        icon = StashistaIcons.Share,
                    )
                }
            }
        }
    }
}

/** A search for [name] on the app, for creators whose profile address is not known. */
private fun searchUrl(app: String, name: String): String? {
    val query = Uri.encode(name)
    return when (app.lowercase(Locale.ROOT)) {
        "youtube" -> "https://www.youtube.com/results?search_query=$query"
        "instagram" -> "https://www.instagram.com/explore/search/keyword/?q=$query"
        "pinterest" -> "https://www.pinterest.com/search/pins/?q=$query"
        "facebook" -> "https://www.facebook.com/search/top?q=$query"
        "tiktok" -> "https://www.tiktok.com/search?q=$query"
        "x" -> "https://x.com/search?q=$query"
        "threads" -> "https://www.threads.net/search?q=$query"
        "reddit" -> "https://www.reddit.com/search/?q=$query"
        else -> null
    }
}

/** One app under the name, with its follower count; opens the real profile when known. */
@Composable
private fun App(app: String, person: Person, onOpen: (String) -> Unit) {
    val colors = StashistaTheme.colors
    val creator = person.creators.find { it.platform.equals(app, true) }
    val url = creator?.profileUrl?.takeIf { it.isNotBlank() }
    val followers = creator?.followers?.let {
        stringResource(
            if (app.equals("YouTube", true)) R.string.videos_app_subscribers else R.string.videos_app_followers,
            app, PriceDisplay.short(it.toDouble()),
        )
    }
    val open = stringResource(R.string.videos_open_profile)
    // Drawn as one text line; Compose widens what a finger can hit to 48 dp.
    Row(
        if (url == null) Modifier else Modifier.clickable(onClickLabel = open, role = Role.Button) { onOpen(url) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(sourceIcon(app, false), null, Modifier.size(15.dp), tint = colors.primary)
        Text(followers ?: app, color = colors.text2, style = MaterialTheme.typography.bodyMedium)
    }
}

/** 86 dp round picture in a yellow ring; initials while there is none. Decoration: the name is beside it. */
@Composable
internal fun Picture(name: String, url: String?, known: Boolean, size: Dp = 92.dp) {
    val colors = StashistaTheme.colors
    val loader = LocalLinkImageLoader.current
    Box(
        Modifier.size(size).border(3.dp, colors.action, CircleShape).padding(6.dp).clip(CircleShape).background(colors.container)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (known) {
            Text(initials(name), color = colors.primary, style = MaterialTheme.typography.displaySmall, maxLines = 1)
        } else {
            Icon(StashistaIcons.Person, null, Modifier.size(40.dp), tint = colors.primary)
        }
        if (url != null && loader != null) AsyncImage(url, null, loader, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

internal fun initials(name: String): String = name.split(' ', '_', '.', '-')
    .mapNotNull { word -> word.codePoints().filter(Character::isLetterOrDigit).findFirst().let { if (it.isPresent) it.asInt else null } }
    .take(2)
    .joinToString("") { String(Character.toChars(it)) }
    .uppercase()

@Composable
private fun Stat(value: Int, label: String) {
    val colors = StashistaTheme.colors
    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "$value $label" }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$value", color = colors.text, style = MaterialTheme.typography.headlineSmall)
        Text(label, color = colors.text2, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Normal, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Tabs(chosen: Int, onChoose: (Int) -> Unit) {
    val colors = StashistaTheme.colors
    Box(Modifier.fillMaxWidth().background(colors.background).padding(top = 10.dp, bottom = Spacing.s), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            listOf<Pair<Int, ImageVector>>(
                R.string.videos_tab_all_videos to StashistaIcons.Grid,
                R.string.videos_tab_not_watched to StashistaIcons.PlayCircle,
                R.string.videos_favourites to StashistaIcons.Heart,
            ).forEachIndexed { index, (label, icon) ->
                val on = index == chosen
                Column(
                    Modifier.weight(1f).selectable(on, role = Role.Tab) { onChoose(index) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FlowRow(
                        Modifier.heightIn(min = Spacing.touchTarget).padding(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(icon, null, Modifier.size(17.dp).align(Alignment.CenterVertically), tint = if (on) colors.primary else colors.text2)
                        Text(
                            stringResource(label),
                            Modifier.align(Alignment.CenterVertically),
                            color = if (on) colors.text else colors.text2,
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(2.5.dp).background(if (on) colors.primary else androidx.compose.ui.graphics.Color.Transparent))
                }
            }
        }
    }
}
