package com.stashista.core.ui.avatar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.ui.R

/** Pick each part of the avatar with a live preview. Works offline; nothing is saved until Done. */
@Composable
fun AvatarBuilder(initial: AvatarRecipe, onDone: (AvatarRecipe) -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    var recipe by rememberSaveable(stateSaver = RecipeSaver) { mutableStateOf(initial) }
    val colors = StashistaTheme.colors
    Column(modifier.fillMaxWidth().padding(vertical = Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
        Text(stringResource(R.string.avatar_title), Modifier.padding(horizontal = Spacing.l).semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = colors.text)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            UserAvatar(null, recipe, stringResource(R.string.avatar_preview), 112.dp)
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Part(R.string.avatar_part_face, AvatarParts.FACES, recipe.face, { recipe = recipe.copy(face = it) }) { Shape(recipe.copy(face = it)) }
            Part(R.string.avatar_part_skin, AvatarParts.SKINS, recipe.skin, { recipe = recipe.copy(skin = it) }) { Swatch(AvatarParts.skinColors[it]) }
            Part(R.string.avatar_part_hair, AvatarParts.HAIRS, recipe.hair, { recipe = recipe.copy(hair = it) }) { Shape(recipe.copy(hair = it)) }
            Part(R.string.avatar_part_hair_color, AvatarParts.HAIR_COLORS, recipe.hairColor, { recipe = recipe.copy(hairColor = it) }) { Swatch(AvatarParts.hairColors[it]) }
            Part(R.string.avatar_part_accessory, AvatarParts.ACCESSORIES, recipe.accessory, { recipe = recipe.copy(accessory = it) }) { Shape(recipe.copy(accessory = it)) }
            Part(R.string.avatar_part_background, AvatarParts.BACKGROUNDS, recipe.background, { recipe = recipe.copy(background = it) }) { Swatch(AvatarParts.backgroundColors[it]) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.l), Arrangement.spacedBy(Spacing.s, Alignment.End), Alignment.CenterVertically) {
            TextButton(onCancel, Modifier.defaultMinSize(minHeight = Spacing.touchTarget)) { Text(stringResource(R.string.cancel)) }
            Button({ onDone(recipe) }, Modifier.defaultMinSize(minHeight = Spacing.touchTarget), shape = StashistaTheme.shapes.button) {
                Text(stringResource(R.string.avatar_done))
            }
        }
    }
}

private val RecipeSaver = androidx.compose.runtime.saveable.Saver<AvatarRecipe, String>(
    save = { it.toJson() },
    restore = { avatarRecipeOf(it) },
)

@Composable
private fun Shape(recipe: AvatarRecipe) = UserAvatar(null, recipe, "", 40.dp, Modifier.semantics { contentDescription = "" })

@Composable
private fun Swatch(color: Color) = Box(Modifier.size(40.dp).clip(CircleShape).background(color))

/** One row of choices. Each is a 48 dp radio button; the chosen one has a ring (and the "selected" state for TalkBack). */
@Composable
private fun Part(label: Int, count: Int, selected: Int, onSelect: (Int) -> Unit, option: @Composable (Int) -> Unit) {
    val colors = StashistaTheme.colors
    val name = stringResource(label)
    Column {
        Text(name, Modifier.padding(horizontal = Spacing.l).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = colors.text2)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = Spacing.m),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            repeat(count) { i ->
                val on = i == selected
                val description = stringResource(R.string.avatar_option, name, i + 1, count)
                Box(
                    Modifier.size(Spacing.touchTarget).clip(CircleShape)
                        .then(if (on) Modifier.border(BorderStroke(2.dp, colors.primary), CircleShape) else Modifier)
                        .selectable(on, role = Role.RadioButton, onClick = { onSelect(i) })
                        .semantics { contentDescription = description },
                    contentAlignment = Alignment.Center,
                ) { option(i) }
            }
        }
    }
}
