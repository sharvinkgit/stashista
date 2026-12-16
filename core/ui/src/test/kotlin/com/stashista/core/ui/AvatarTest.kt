package com.stashista.core.ui

import com.stashista.core.ui.avatar.AvatarParts
import com.stashista.core.ui.avatar.AvatarRecipe
import com.stashista.core.ui.avatar.avatarRecipeOf
import com.stashista.core.ui.avatar.photoFileIn
import com.stashista.core.ui.avatar.toJson
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class) // org.json is real only under Robolectric
class AvatarTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun jsonRoundTripKeepsEveryPart() {
        val recipe = AvatarRecipe(3, 5, 7, 6, 4, 2)
        assertEquals(recipe, avatarRecipeOf(recipe.toJson()))
        assertEquals("""{"v":1,"face":0,"skin":2,"hair":0,"hairColor":0,"acc":0,"bg":0}""", AvatarRecipe().toJson())
    }

    @Test fun badJsonOrVersionIsNull() {
        listOf(null, "", " ", "nope", "[]", "{", """{"face":1}""", """{"v":2,"face":1}""").forEach {
            assertNull(it, avatarRecipeOf(it))
        }
    }

    @Test fun anIndexOutOfRangeBecomesThatPartsDefault() {
        val r = avatarRecipeOf("""{"v":1,"face":9,"skin":-1,"hair":8,"hairColor":99,"acc":6,"bg":3}""")
        assertEquals(AvatarRecipe(face = 0, skin = 2, hair = 0, hairColor = 0, accessory = 0, background = 3), r)
        assertEquals(AvatarRecipe(face = 1), avatarRecipeOf("""{"v":1,"face":1,"skin":"x"}"""))
    }

    @Test fun everyPartBuildsAPicture() {
        repeat(AvatarParts.FACES) { assertNotNull(AvatarParts.vector(AvatarRecipe(face = it))) }
        repeat(AvatarParts.HAIRS) { assertNotNull(AvatarParts.vector(AvatarRecipe(hair = it))) }
        repeat(AvatarParts.ACCESSORIES) { assertNotNull(AvatarParts.vector(AvatarRecipe(accessory = it))) }
        assertEquals(AvatarParts.SKINS, AvatarParts.skinColors.size)
        assertEquals(AvatarParts.HAIR_COLORS, AvatarParts.hairColors.size)
        assertEquals(AvatarParts.BACKGROUNDS, AvatarParts.backgroundColors.size)
    }

    @Test fun aPhotoNameMustBeAPlainFileInsideThePhotosFolder() {
        val dir = tmp.newFolder("photos")
        assertEquals(File(dir, "a.jpg"), photoFileIn(dir, "a.jpg"))
        listOf("", ".", "..", "../x.jpg", "a/b.jpg", "a\\b.jpg", "/etc/passwd", "a\u0000.jpg").forEach { assertNull(it, photoFileIn(dir, it)) }
    }
}
