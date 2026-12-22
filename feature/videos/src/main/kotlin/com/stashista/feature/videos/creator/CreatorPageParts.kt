package com.stashista.feature.videos.creator

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaIcons
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Creator
import com.stashista.core.model.CreatorMatch
import com.stashista.core.model.CreatorSite
import com.stashista.core.model.Failure
import com.stashista.core.model.MatchStrength
import com.stashista.core.model.PriceDisplay
import com.stashista.core.model.SiteKind
import com.stashista.core.ui.failureText
import com.stashista.core.ui.shell.AppSheet
import com.stashista.core.ui.shell.AppTextField
import com.stashista.core.ui.shell.BoxRow
import com.stashista.core.ui.shell.IconTouch
import com.stashista.core.ui.shell.OutlineButton
import com.stashista.core.ui.shell.PrimaryButton
import com.stashista.core.ui.shell.RowBox
import com.stashista.core.ui.shell.SectionLabel
import com.stashista.core.ui.shell.SheetChoice
import com.stashista.feature.videos.R

/** Join, separate and creator websites: the parts of the profile that are about the creator, not the videos. */

internal enum class PageSheet { MENU, JOIN, SEPARATE }

private const val PICKS = 50

private val Creator.shownName: String get() = displayName?.takeIf { it.isNotBlank() } ?: handle

/** The websites as rows, then "Add website". Only checked sites are ever stored (adult ones are refused). */
@Composable
internal fun Websites(sites: List<CreatorSite>, vm: CreatorProfileViewModel) {
    Column {
        SectionLabel(stringResource(R.string.videos_websites))
        RowBox {
            sites.forEach { site ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BoxRow(
                        site.domain,
                        Modifier.weight(1f),
                        onClick = { vm.openProfile(site.url) },
                        second = stringResource(
                            when {
                                site.addedByUser -> R.string.videos_site_yours
                                site.kind == SiteKind.SHOP -> R.string.videos_site_shop
                                else -> R.string.videos_site_popular
                            },
                        ),
                    )
                    if (site.addedByUser) {
                        IconTouch(StashistaIcons.Close, stringResource(R.string.videos_site_remove, site.domain), { vm.removeSite(site.id) })
                    }
                }
            }
            BoxRow(stringResource(R.string.videos_site_add), onClick = vm::openAddSite, icon = StashistaIcons.Add)
        }
    }
}

/** "Same creator?": both profiles side by side. */
@Composable
internal fun QuestionCard(match: CreatorMatch, onAnswer: (Boolean) -> Unit) {
    val colors = StashistaTheme.colors
    RowBox(Modifier.padding(start = 18.dp, end = 18.dp, top = Spacing.m)) {
        Column(Modifier.fillMaxWidth().padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Text(
                stringResource(R.string.videos_same_creator),
                Modifier.semantics { heading() },
                color = colors.text,
                style = MaterialTheme.typography.titleSmall,
            )
            if (match.strength == MatchStrength.STRONG) {
                Text(stringResource(R.string.videos_same_linked), color = colors.text2, style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                listOf(match.a, match.b).forEach { Side(it, Modifier.weight(1f)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                PrimaryButton(stringResource(R.string.videos_yes), { onAnswer(true) }, Modifier.weight(1f))
                OutlineButton(stringResource(R.string.videos_no), { onAnswer(false) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Side(creator: Creator, modifier: Modifier) {
    val colors = StashistaTheme.colors
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Picture(creator.shownName, creator.avatarUrl?.takeIf { it.isNotBlank() }, known = true, size = 72.dp)
        Text("@${creator.handle}", color = colors.text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        val followers = creator.followers?.let {
            stringResource(
                if (creator.platform.equals("YouTube", true)) R.string.videos_app_subscribers else R.string.videos_app_followers,
                creator.platform, PriceDisplay.short(it.toDouble()),
            )
        }
        Text(followers ?: creator.platform, color = colors.text2, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}

/** The three-dot menu and what it opens. [onSheet] with null closes. */
@Composable
internal fun PageSheets(
    sheet: PageSheet,
    person: Person,
    others: List<Creator>,
    onJoin: (String) -> Unit,
    onSeparate: (String) -> Unit,
    onSheet: (PageSheet?) -> Unit,
) {
    val close = { onSheet(null) }
    when (sheet) {
        PageSheet.MENU -> AppSheet(stringResource(R.string.videos_creator_options), close) {
            SheetChoice(stringResource(R.string.videos_join), { onSheet(PageSheet.JOIN) }, icon = StashistaIcons.People)
            if (person.creators.size > 1) {
                SheetChoice(stringResource(R.string.videos_separate), { onSheet(PageSheet.SEPARATE) }, icon = StashistaIcons.Person)
            }
        }
        PageSheet.JOIN -> AppSheet(stringResource(R.string.videos_join), close) {
            var query by rememberSaveable { mutableStateOf("") }
            val text = query.trim().removePrefix("@")
            val found = others.filter { it.handle.contains(text, true) || it.shownName.contains(text, true) }
            if (others.isEmpty()) {
                Text(stringResource(R.string.videos_join_none), style = MaterialTheme.typography.bodyMedium)
            } else {
                AppTextField(query, { query = it }, placeholder = stringResource(R.string.videos_join_search))
                // shortcut: the first 50 matches only, searching narrows them; use a lazy list if people need to scroll further.
                found.take(PICKS).forEach { other ->
                    SheetChoice(
                        stringResource(R.string.videos_creator_on, other.shownName, other.handle, other.platform),
                        {
                            onJoin(other.id)
                            close()
                        },
                    )
                }
            }
        }
        PageSheet.SEPARATE -> {
            var chosen by rememberSaveable { mutableStateOf<String?>(null) }
            val creator = person.creators.find { it.id == chosen }
            AppSheet(stringResource(R.string.videos_separate), close) {
                if (creator == null) {
                    person.creators.forEach {
                        SheetChoice(stringResource(R.string.videos_creator_on, it.shownName, it.handle, it.platform), { chosen = it.id })
                    }
                } else {
                    Text(
                        stringResource(R.string.videos_separate_ask, creator.handle, creator.platform),
                        Modifier.padding(bottom = Spacing.m),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    PrimaryButton(
                        stringResource(R.string.videos_separate_yes),
                        {
                            onSeparate(creator.id)
                            close()
                        },
                        Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
internal fun AddSiteSheet(state: AddSite, onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var url by rememberSaveable { mutableStateOf("") }
    val app = stringResource(com.stashista.core.ui.R.string.app_name)
    val error = when (state.failure) {
        null -> null
        Failure.INVALID_LINK -> stringResource(R.string.videos_site_bad)
        Failure.SITE_BLOCKED -> stringResource(R.string.videos_site_blocked, app)
        Failure.OFFLINE -> stringResource(R.string.videos_site_offline)
        else -> failureText(state.failure)
    }
    AppSheet(stringResource(R.string.videos_site_add), onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            AppTextField(
                url,
                { url = it },
                label = stringResource(R.string.videos_site_address),
                error = error,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            PrimaryButton(
                stringResource(R.string.videos_site_save),
                { onAdd(url) },
                Modifier.fillMaxWidth(),
                enabled = url.isNotBlank() && !state.busy,
            )
        }
    }
}
