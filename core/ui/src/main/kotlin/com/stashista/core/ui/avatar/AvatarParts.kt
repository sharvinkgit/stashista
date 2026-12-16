package com.stashista.core.ui.avatar

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The avatar pieces, drawn for this app on a 100 by 100 canvas (no stock art, no network). One [ImageVector] is built
 * per recipe from the layers: background, shoulders, hair behind the head, face, eyes and mouth, hair in front,
 * accessory. Colours are fixed so an avatar looks the same in light and dark.
 */
object AvatarParts {
    const val FACES = 4
    const val SKINS = 6
    const val HAIRS = 8
    const val HAIR_COLORS = 8
    const val ACCESSORIES = 6
    const val BACKGROUNDS = 8

    val skinColors = listOf(0xFFF6D7C3, 0xFFEFC2A0, 0xFFD9A47C, 0xFFB97F58, 0xFF8D5A3B, 0xFF5E3A27).map(::Color)
    val hairColors = listOf(0xFF2A1F1A, 0xFF4A3021, 0xFF7A4B2A, 0xFFB8803E, 0xFFD9B55F, 0xFF9A9A9A, 0xFFB5432E, 0xFF3C5A8A).map(::Color)

    /** Background and shirt colour, light enough for black text on top and dark enough to see the head against. */
    val backgroundColors = listOf(0xFFC9E6ED, 0xFFD3E6D3, 0xFFECDEC9, 0xFFF3D9CF, 0xFFDCE0E8, 0xFFE7DBFB, 0xFFF4E4A8, 0xFFCFE4F7).map(::Color)
    private val shirtColors = listOf(0xFF026071, 0xFF2F5F32, 0xFF7C5503, 0xFF973E16, 0xFF32353C, 0xFF5B3FA0, 0xFF8A6B00, 0xFF1C4CC8).map(::Color)

    private val ink = Color(0xFF2B2B2B)
    private val gold = Color(0xFFE0B040)
    private val capColor = Color(0xFF3B6EA8)
    private val bandColor = Color(0xFFD9544D)

    private val faces = listOf(
        "M26 52a24 25 0 1 1 48 0a24 25 0 1 1-48 0Z",
        "M29 50a21 28 0 1 1 42 0a21 28 0 1 1-42 0Z",
        "M27 38q0-12 12-12h22q12 0 12 12v20q0 20-23 20t-23-20Z",
        "M26 40q0-14 14-14h20q14 0 14 14c0 14-8 28-24 38c-16-10-24-24-24-38Z",
    )
    private const val SHOULDERS = "M16 100C16 82 32 76 50 76S84 82 84 100Z"
    private const val FRINGE = "M24 50C20 22 36 14 50 14S80 22 76 50C74 40 70 34 62 31C52 36 38 36 30 32C27 38 25 44 24 50Z"
    private const val CROP = "M24 48C20 22 36 14 50 14S80 22 76 48C72 40 70 34 66 31C58 36 42 36 34 31C30 34 28 40 24 48Z"
    private const val SIDE = "M24 50C20 22 36 14 52 14C68 14 82 24 76 50C74 38 66 30 58 28C50 36 36 36 28 34C26 40 25 44 24 50Z"
    private const val BUZZ = "M26 44C24 26 36 20 50 20S76 26 74 44C70 34 62 30 50 30S30 34 26 44Z"
    private const val BUN = "M41 11a9 9 0 1 0 18 0a9 9 0 1 0-18 0Z$CROP"
    private val curls = listOf(30 to 34, 40 to 24, 52 to 20, 63 to 24, 72 to 34, 27 to 46, 74 to 46)
        .joinToString("") { (x, y) -> "M${x - 10} ${y}a10 10 0 1 0 20 0a10 10 0 1 0-20 0Z" }

    // hair[i] = (behind the head, in front of the forehead); index 0 is no hair
    private val hair = listOf(
        "" to "",
        "" to CROP,
        "" to SIDE,
        "" to BUZZ,
        "M22 60C18 28 34 12 50 12S82 28 78 60L80 88L20 88Z" to FRINGE,
        "M22 62C18 28 34 12 50 12S82 28 78 62C78 70 74 72 70 72L30 72C26 72 22 70 22 62Z" to FRINGE,
        "" to BUN,
        "" to curls,
    )

    private const val EYES = "M41 54h.01M59 54h.01"
    private const val MOUTH = "M43 65q7 5 14 0"
    private const val GLASSES = "M31 49h15v11H31ZM54 49h15v11H54ZM46 53h8"
    private const val ROUND_GLASSES = "M33 55a7 7 0 1 0 14 0a7 7 0 1 0-14 0ZM53 55a7 7 0 1 0 14 0a7 7 0 1 0-14 0ZM47 54q3-2 6 0"
    private const val EARRINGS = "M26 62a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0-5 0ZM69 62a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0-5 0Z"
    private const val CAP = "M22 38C22 18 36 12 50 12S78 18 78 38ZM20 38h60q6 0 8 6H20Z"
    private const val HEADBAND = "M25 37Q50 25 75 37L75 43Q50 31 25 43Z"

    /** Builds the picture for [recipe]. The recipe's indexes are assumed in range; [avatarRecipeOf] guarantees it. */
    fun vector(recipe: AvatarRecipe): ImageVector {
        val skin = skinColors[recipe.skin.coerceIn(0, SKINS - 1)]
        val hairColor = hairColors[recipe.hairColor.coerceIn(0, HAIR_COLORS - 1)]
        val bg = recipe.background.coerceIn(0, BACKGROUNDS - 1)
        val (behind, front) = hair[recipe.hair.coerceIn(0, HAIRS - 1)]
        val b = ImageVector.Builder("Avatar", 100.dp, 100.dp, 100f, 100f)
        fun fill(path: String, color: Color) {
            if (path.isNotEmpty()) b.addPath(addPathNodes(path), fill = SolidColor(color))
        }
        fun line(path: String, width: Float, color: Color = ink) {
            b.addPath(
                addPathNodes(path), stroke = SolidColor(color), strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
        fill("M0 0h100v100H0Z", backgroundColors[bg])
        fill(SHOULDERS, shirtColors[bg])
        fill("M43 66h14v14H43Z", skin)
        fill(behind, hairColor)
        fill(faces[recipe.face.coerceIn(0, FACES - 1)], skin)
        line(EYES, 4.5f)
        line(MOUTH, 2f)
        fill(front, hairColor)
        when (recipe.accessory) {
            1 -> line(GLASSES, 2f)
            2 -> line(ROUND_GLASSES, 2f)
            3 -> fill(EARRINGS, gold)
            4 -> fill(CAP, capColor)
            5 -> fill(HEADBAND, bandColor)
        }
        return b.build()
    }
}
