package com.stashista.core.designsystem

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Corner shapes (docs/REDESIGN.md section 2.3). Read them with `StashistaTheme.shapes`. */
@Immutable
data class StashistaShapes(
    val button: RoundedCornerShape,
    /** Search and text fields, icon buttons. */
    val field: RoundedCornerShape,
    /** Cards and panels. */
    val card: RoundedCornerShape,
    val tile: RoundedCornerShape,
    val tileImage: RoundedCornerShape,
    /** Square product picture. */
    val productImage: RoundedCornerShape,
    val addButton: RoundedCornerShape,
    /** Menus and dialogs. */
    val menu: RoundedCornerShape,
    /** Settings box. */
    val box: RoundedCornerShape,
    /** Source chip. */
    val chip: RoundedCornerShape,
    /** Filter chip. */
    val filter: RoundedCornerShape,
    /** Bottom sheet, top corners only. */
    val sheet: RoundedCornerShape,
) {
    /** What Material components use when a screen does not pass a shape. */
    internal fun material() = Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = menu,
        large = box,
        extraLarge = RoundedCornerShape(22.dp),
    )
}

internal val ThevaShapes = StashistaShapes(
    button = RoundedCornerShape(14.dp),
    field = RoundedCornerShape(12.dp),
    card = RoundedCornerShape(13.dp),
    tile = RoundedCornerShape(16.dp),
    tileImage = RoundedCornerShape(9.dp),
    productImage = RoundedCornerShape(13.dp),
    addButton = RoundedCornerShape(10.dp),
    menu = RoundedCornerShape(16.dp),
    box = RoundedCornerShape(16.dp),
    chip = RoundedCornerShape(16.dp),
    filter = RoundedCornerShape(8.dp),
    sheet = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
)

/** The only spacing steps (DESIGN.md section 4). */
object Spacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp

    val screenEdge = 13.dp
    val imageToTitle = 8.dp
    val gridGap = 6.dp
    val productGridGap = 6.dp

    /** Smallest touch target. */
    val touchTarget = 48.dp
    val icon = 24.dp
}

/** Drawn sizes at 412 dp wide. What a finger hits is never under [Spacing.touchTarget]; see section 2.3. */
object Sizes {
    val header = 38.dp
    val logo = 26.dp
    val headerIcon = 18.dp
    val avatar = 26.dp
    val avatarRing = 2.dp

    val searchField = 38.dp
    val searchIcon = 19.dp
    val searchPadding = 10.dp
    /** Edge of fields and switches. */
    val fieldLine = 1.5.dp
    /** Edge of chips and line buttons. */
    val chipLine = 1.25.dp

    val segment = 32.dp
    val segmentCorner = 9.dp
    val segmentPadding = 3.dp
    val segmentIcon = 16.dp

    val sourceChip = 32.dp
    val sourceChipPadding = 11.dp
    val sourceChipAllPadding = 14.dp
    val sourceChipIcon = 15.dp
    /** The chip row fades out over this much at its end. */
    val chipFade = 32.dp
    val filterChip = 29.dp
    val filterChipStartPadding = 8.dp
    val filterChipEndPadding = 9.dp
    val filterChipIcon = 14.dp
    val countBubble = 17.dp
    val chipGap = 6.dp
    val headingRow = 32.dp

    val cardLine = 1.dp
    val cardPicture = 83.dp
    val cardTextStart = 5.dp
    val cardTextTop = 8.dp
    val cardTextEnd = 6.dp
    val cardTextBottom = 7.dp
    val badgeInset = 5.dp
    val badgeCorner = 5.dp
    val dotsCircle = 20.dp
    val dotsInset = 4.dp
    val dotsTouch = 44.dp
    val tagCorner = 5.dp
    val tagPadding = 5.dp
    val tagGap = 3.dp
    val tagTouch = 24.dp
    val heart = 15.dp
    val heartTouch = 44.dp

    val otherRow = 84.dp
    val otherTile = 44.dp
    val otherTileCorner = 13.dp
    val groupGap = 10.dp
    const val GROUP_STRIP_RATIO = 2.3f
    val groupStripGap = 2.dp
    val groupRow = 60.dp
    val groupRowPictureWidth = 60.dp
    val groupRowPictureHeight = 44.dp
    val groupRowLineStart = 80.dp

    val settingsRow = 52.dp
    val profileRow = 54.dp
    val rowIcon = 20.dp
    val rowGap = 12.dp
    val rowLineStart = 44.dp

    val sheetStart = 16.dp
    val sheetTop = 10.dp
    val sheetBottom = 32.dp
    const val SHEET_HEIGHT = 0.8f
    const val ADD_SHEET_HEIGHT = 0.92f
    val choiceRow = 48.dp
    val button = 48.dp

    val barMarkWidth = 46.dp
    val barMarkHeight = 28.dp
    val barMarkCorner = 14.dp
    val barIcon = 20.dp

    val sheetMaxWidth = 480.dp
    val formMaxWidth = 600.dp
}

/** Everything is flat except these. */
object Elevation {
    val addButton = 3.dp
    /** Cards, drawn at 6% of black. */
    val card = 2.dp
    /** Menus, sheets and dialogs. */
    val floating = 6.dp
}

/**
 * Grid columns. 3 per row is adaptive, so wide windows get more by themselves and large text gets fewer.
 * Read it with `StashistaTheme.grid`.
 */
@Immutable
class GridSpec internal constructor(private val itemsPerRow: Int, private val textScale: Float) {
    /** Narrowest card when 3 per row is chosen: 100.8 dp times the text size setting. */
    fun tileMinWidth(@Suppress("UNUSED_PARAMETER") windowWidth: Dp): Dp = 100.8.dp * textScale

    /** Home, folders and profiles. */
    fun tiles(windowWidth: Dp): GridCells =
        if (itemsPerRow == 2) GridCells.Fixed(2) else GridCells.Adaptive(tileMinWidth(windowWidth))

    /** The old products screen: 2 across on a phone, adaptive on larger windows. */
    fun products(windowWidth: Dp): GridCells = when {
        windowWidth < 600.dp -> GridCells.Fixed(2)
        windowWidth < 840.dp -> GridCells.Adaptive(200.dp)
        else -> GridCells.Adaptive(220.dp)
    }

    override fun equals(other: Any?) =
        other is GridSpec && other.itemsPerRow == itemsPerRow && other.textScale == textScale

    override fun hashCode() = 31 * itemsPerRow + textScale.hashCode()
}
