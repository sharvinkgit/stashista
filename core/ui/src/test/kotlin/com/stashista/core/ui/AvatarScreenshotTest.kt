package com.stashista.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dropbox.differ.SimpleImageComparator
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.stashista.core.designsystem.Spacing
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.ui.avatar.AvatarBuilder
import com.stashista.core.ui.avatar.AvatarRecipe
import com.stashista.core.ui.avatar.UserAvatar
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Six recipes (every face, a spread of hair, colours and extras) at 72 dp, a letter and a builder, Regular, light and dark. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h1400dp-mdpi")
class AvatarScreenshotTest {
    @Test fun avatars_light() = shot("avatars", false) { Avatars() }
    @Test fun avatars_dark() = shot("avatars", true) { Avatars() }
    @Test fun avatarbuilder_light() = shot("avatarbuilder", false) { AvatarBuilder(recipes[2], {}, {}) }
    @Test fun avatarbuilder_dark() = shot("avatarbuilder", true) { AvatarBuilder(recipes[2], {}, {}) }

    private fun shot(name: String, dark: Boolean, content: @Composable () -> Unit) = captureRoboImage(
        filePath = "src/test/screenshots/${name}_${if (dark) "dark" else "light"}_1x.png",
        roborazziOptions = RoborazziOptions(
            compareOptions = RoborazziOptions.CompareOptions(
                changeThreshold = 0.001f,
                imageComparator = SimpleImageComparator(maxDistance = 0.04f, hShift = 1, vShift = 1),
            ),
        ),
    ) {
        StashistaTheme(darkTheme = dark) {
            Box(Modifier.width(360.dp).background(StashistaTheme.colors.background).padding(Spacing.screenEdge)) { content() }
        }
    }
}

private val recipes = listOf(
    AvatarRecipe(face = 0, skin = 0, hair = 1, hairColor = 1, accessory = 0, background = 0),
    AvatarRecipe(face = 1, skin = 1, hair = 4, hairColor = 0, accessory = 2, background = 1),
    AvatarRecipe(face = 2, skin = 3, hair = 2, hairColor = 6, accessory = 1, background = 5),
    AvatarRecipe(face = 3, skin = 4, hair = 7, hairColor = 0, accessory = 3, background = 3),
    AvatarRecipe(face = 0, skin = 2, hair = 5, hairColor = 3, accessory = 5, background = 6),
    AvatarRecipe(face = 1, skin = 5, hair = 6, hairColor = 7, accessory = 4, background = 7),
)

@Composable
private fun Avatars() {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            recipes.forEachIndexed { i, r -> UserAvatar(null, r, "Avatar $i", 96.dp) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            UserAvatar(null, null, "Sharvin", 48.dp)
            UserAvatar(null, null, "", 48.dp)
            UserAvatar(null, recipes[0], "Small", 32.dp)
        }
    }
}
